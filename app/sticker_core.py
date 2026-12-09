"""核心转换 / Telegram 下载逻辑（v1.2：FFmpeg 双通道 GIF 调色板 + 微信体积自动压制 + 敏感信息脱敏）"""
from __future__ import annotations

import http.client
import json
import os
import re
import shutil
import socket
import ssl
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Callable

from PIL import Image

SUPPORTED_EXT = {".webp", ".webm", ".tgs", ".mp4"}
NO_WINDOW = 0x08000000 if os.name == "nt" else 0  # CREATE_NO_WINDOW

_TOKEN_REDACT_RE = re.compile(r"bot\d+:[A-Za-z0-9_-]{10,}")
_SESSDATA_REDACT_RE = re.compile(r"(?i)SESSDATA=[^;\s]+")


def redact_secrets(text: str) -> str:
    s = _TOKEN_REDACT_RE.sub("bot***:***", str(text))
    return _SESSDATA_REDACT_RE.sub("SESSDATA=***", s)


# ----------------------------------------------------------------- ffmpeg
def find_ffmpeg() -> str | None:
    cands = []
    if getattr(sys, "frozen", False):
        cands.append(Path(getattr(sys, "_MEIPASS", "")) / "ffmpeg.exe")
        cands.append(Path(sys.executable).parent / "ffmpeg.exe")
    else:
        cands.append(Path(__file__).parent / "ffmpeg.exe")
    for c in cands:
        if c.is_file():
            return str(c)
    return shutil.which("ffmpeg")


# ----------------------------------------------------------------- utils
def unique_path(p: Path) -> Path:
    if not p.exists():
        return p
    i = 1
    while True:
        q = p.with_name(f"{p.stem}_{i}{p.suffix}")
        if not q.exists():
            return q
        i += 1


def safe_name(s: str, max_len: int = 80) -> str:
    cleaned = re.sub(r'[\\/:*?"<>|\r\n\t]+', "_", s).strip(" .")
    return cleaned[:max_len].strip(" .") or "stickers"


def format_size(num_bytes: int) -> str:
    if num_bytes < 1024:
        return f"{num_bytes} B"
    if num_bytes < 1024 * 1024:
        return f"{num_bytes / 1024:.0f} KB"
    if num_bytes < 1024 * 1024 * 1024:
        return f"{num_bytes / (1024 * 1024):.1f} MB"
    return f"{num_bytes / (1024 * 1024 * 1024):.2f} GB"


def collect_files(paths) -> list[Path]:
    out: list[Path] = []
    for p in map(Path, paths):
        if p.is_dir():
            out += sorted(f for f in p.rglob("*") if f.suffix.lower() in SUPPORTED_EXT)
        elif p.is_file() and p.suffix.lower() in SUPPORTED_EXT:
            out.append(p)
    seen, res = set(), []
    for f in out:
        k = str(f.resolve()).lower()
        if k not in seen:
            seen.add(k)
            res.append(f)
    return res


def _flatten_white(im: Image.Image) -> Image.Image:
    bg = Image.new("RGBA", im.size, (255, 255, 255, 255))
    bg.alpha_composite(im.convert("RGBA"))
    return bg.convert("RGB")


# ----------------------------------------------------------------- 转换引擎
class Options:
    def __init__(
        self,
        size: int = 300,
        fps: int = 15,
        white_bg: bool = False,
        max_gif_size_kb: int = 0,
    ):
        self.size = size                      # 动图最大边长，0 = 保持原尺寸
        self.fps = fps                        # 动图帧率，0 = 保持原帧率
        self.white_bg = white_bg              # True = 白底（无透明）
        self.max_gif_size_kb = max_gif_size_kb  # 微信动图体积上限（KB），0 = 不限


def _encode_frames_with_ffmpeg(
    frames: list[Image.Image],
    durations_ms: list[int],
    dst: Path,
    white_bg: bool,
    ffmpeg: str,
) -> bool:
    """使用 FFmpeg palettegen + paletteuse 高质量编码透明/白底 GIF（与 Android 端画质一致）"""
    tmp_dir = Path(tempfile.mkdtemp(prefix="tg_gif_"))
    try:
        concat_lines: list[str] = []
        for idx, (fr, dur) in enumerate(zip(frames, durations_ms)):
            fname = f"frame_{idx:04d}.png"
            fr.save(tmp_dir / fname, format="PNG")
            sec = max(20, int(dur)) / 1000.0
            concat_lines.append(f"file '{fname}'")
            concat_lines.append(f"duration {sec:.4f}")
        concat_lines.append(f"file 'frame_{len(frames) - 1:04d}.png'")
        concat_file = tmp_dir / "concat.txt"
        concat_file.write_text("\n".join(concat_lines) + "\n", encoding="utf-8")

        if white_bg:
            graph = (
                "[0:v]format=rgb24,split[a][b];"
                "[a]palettegen=stats_mode=diff[p];"
                "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle"
            )
        else:
            graph = (
                "[0:v]format=rgba,split[a][b];"
                "[a]palettegen=reserve_transparent=1:stats_mode=diff[p];"
                "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle:alpha_threshold=128"
            )

        cmd = [
            ffmpeg, "-v", "error", "-y",
            "-f", "concat", "-safe", "0",
            "-i", str(concat_file),
            "-filter_complex", graph,
            "-loop", "0",
            str(dst),
        ]
        r = subprocess.run(
            cmd, capture_output=True, text=True, encoding="utf-8",
            errors="replace", creationflags=NO_WINDOW,
        )
        return r.returncode == 0 and dst.exists() and dst.stat().st_size > 0
    finally:
        shutil.rmtree(tmp_dir, ignore_errors=True)


def enforce_gif_size_cap(gif_path: Path, opt: Options, ffmpeg: str | None) -> None:
    """微信动图体积自动压制：若超过 max_gif_size_kb，渐进降尺寸/帧率/调色板色数直至达标"""
    if not opt.max_gif_size_kb or opt.max_gif_size_kb <= 0 or not ffmpeg:
        return
    max_bytes = opt.max_gif_size_kb * 1024
    if not gif_path.exists() or gif_path.stat().st_size <= max_bytes:
        return

    base_size = opt.size if opt.size > 0 else 320
    base_fps = opt.fps if opt.fps > 0 else 15
    passes = [
        (min(base_size, 240), min(base_fps, 12), 128),
        (min(base_size, 200), min(base_fps, 10), 64),
        (min(base_size, 160), min(base_fps, 8), 48),
        (min(base_size, 128), min(base_fps, 6), 32),
    ]

    best_file: Path | None = None
    best_size = gif_path.stat().st_size
    tmp_dir = Path(tempfile.mkdtemp(prefix="tg_gifcap_"))
    try:
        for idx, (max_dim, fps, colors) in enumerate(passes):
            cand = tmp_dir / f"pass_{idx}.gif"
            sf = (
                f"fps={fps},scale='min({max_dim},iw)':'min({max_dim},ih)'"
                ":force_original_aspect_ratio=decrease:flags=lanczos"
            )
            if opt.white_bg:
                graph = (
                    f"[0:v]{sf},format=rgb24,split[a][b];"
                    f"[a]palettegen=max_colors={colors}:stats_mode=diff[p];"
                    "[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle"
                )
            else:
                graph = (
                    f"[0:v]{sf},format=rgba,split[a][b];"
                    f"[a]palettegen=max_colors={colors}:reserve_transparent=1:stats_mode=diff[p];"
                    "[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle:alpha_threshold=128"
                )
            cmd = [
                ffmpeg, "-v", "error", "-y",
                "-i", str(gif_path),
                "-filter_complex", graph,
                "-loop", "0",
                str(cand),
            ]
            r = subprocess.run(
                cmd, capture_output=True, text=True, encoding="utf-8",
                errors="replace", creationflags=NO_WINDOW,
            )
            if r.returncode == 0 and cand.exists() and cand.stat().st_size > 0:
                sz = cand.stat().st_size
                if sz < best_size:
                    best_size = sz
                    best_file = cand
                if sz <= max_bytes:
                    break
        if best_file is not None:
            shutil.copy2(best_file, gif_path)
    finally:
        shutil.rmtree(tmp_dir, ignore_errors=True)


def convert_webp(src: Path, out_dir: Path, opt: Options, ffmpeg: str | None = None) -> Path:
    im = Image.open(src)
    if getattr(im, "is_animated", False) and im.n_frames > 1:
        frames, durs = [], []
        for i in range(im.n_frames):
            im.seek(i)
            fr = im.convert("RGBA")
            if opt.size and max(fr.size) > opt.size:
                fr.thumbnail((opt.size, opt.size), Image.LANCZOS)
            frames.append(_flatten_white(fr) if opt.white_bg else fr)
            durs.append(max(20, im.info.get("duration", 66)))
        dst = unique_path(out_dir / f"{src.stem}.gif")
        if ffmpeg and _encode_frames_with_ffmpeg(frames, durs, dst, opt.white_bg, ffmpeg):
            enforce_gif_size_cap(dst, opt, ffmpeg)
            return dst
        frames[0].save(
            dst, save_all=True, append_images=frames[1:], duration=durs,
            loop=0, disposal=2, optimize=False,
        )
        enforce_gif_size_cap(dst, opt, ffmpeg)
        return dst
    dst = unique_path(out_dir / f"{src.stem}.png")
    im = im.convert("RGBA")
    (_flatten_white(im) if opt.white_bg else im).save(dst, optimize=True)
    return dst


def convert_video(src: Path, out_dir: Path, opt: Options, ffmpeg: str) -> Path:
    dst = unique_path(out_dir / f"{src.stem}.gif")
    chain = []
    if opt.fps:
        chain.append(f"fps={opt.fps}")
    if opt.size:
        chain.append(
            f"scale='min({opt.size},iw)':'min({opt.size},ih)'"
            ":force_original_aspect_ratio=decrease:flags=lanczos"
        )
    chain.append("format=rgba")
    pre = ",".join(chain)
    if opt.white_bg:
        graph = (
            f"[0:v]{pre},split[x][y];[x]drawbox=c=white:t=fill[bg];"
            "[bg][y]overlay=format=auto,format=rgb24,split[a][b];"
            "[a]palettegen=stats_mode=diff[p];"
            "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle"
        )
    else:
        graph = (
            f"[0:v]{pre},split[a][b];"
            "[a]palettegen=reserve_transparent=1:stats_mode=diff[p];"
            "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle"
            ":alpha_threshold=128"
        )
    decoders = ["libvpx-vp9", "libvpx", None] if src.suffix.lower() == ".webm" else [None]
    last_err = ""
    for dec in decoders:
        cmd = [ffmpeg, "-v", "error", "-y"]
        if dec:
            cmd += ["-c:v", dec]
        cmd += ["-i", str(src), "-filter_complex", graph, "-loop", "0", str(dst)]
        r = subprocess.run(
            cmd, capture_output=True, text=True, encoding="utf-8",
            errors="replace", creationflags=NO_WINDOW,
        )
        if r.returncode == 0 and dst.exists() and dst.stat().st_size > 0:
            enforce_gif_size_cap(dst, opt, ffmpeg)
            return dst
        lines = (r.stderr or "").strip().splitlines()
        last_err = lines[-1] if lines else "未知错误"
    if dst.exists():
        dst.unlink()
    raise RuntimeError(f"ffmpeg 转换失败: {last_err}")


def convert_tgs(src: Path, out_dir: Path, opt: Options, ffmpeg: str | None = None) -> Path:
    from rlottie_python import LottieAnimation

    dst = unique_path(out_dir / f"{src.stem}.gif")
    anim = LottieAnimation.from_tgs(str(src))
    w, h = anim.lottie_animation_get_size()
    total = anim.lottie_animation_get_totalframe()
    src_fps = anim.lottie_animation_get_framerate() or 60
    size = opt.size or max(w, h)
    scale = size / max(w, h)
    tw, th = max(1, round(w * scale)), max(1, round(h * scale))
    fps = min(opt.fps or src_fps, src_fps, 50)
    step = src_fps / fps
    frames = []
    n = 0.0
    while round(n) < total:
        fr = anim.render_pillow_frame(frame_num=int(round(n)), width=tw, height=th).convert("RGBA")
        frames.append(_flatten_white(fr) if opt.white_bg else fr)
        n += step
    if not frames:
        raise RuntimeError("TGS 动画没有可渲染的帧")
    dur = max(20, round(1000 / fps))
    if ffmpeg and _encode_frames_with_ffmpeg(frames, [dur] * len(frames), dst, opt.white_bg, ffmpeg):
        enforce_gif_size_cap(dst, opt, ffmpeg)
        return dst
    frames[0].save(
        dst, save_all=True, append_images=frames[1:], duration=dur,
        loop=0, disposal=2, optimize=False,
    )
    enforce_gif_size_cap(dst, opt, ffmpeg)
    return dst


def convert_file(src: Path, out_dir: Path, opt: Options, ffmpeg: str | None) -> Path:
    out_dir.mkdir(parents=True, exist_ok=True)
    ext = src.suffix.lower()
    if ext == ".webp":
        return convert_webp(src, out_dir, opt, ffmpeg)
    if ext in (".webm", ".mp4"):
        if not ffmpeg:
            raise RuntimeError("找不到 ffmpeg，无法转换视频贴纸")
        return convert_video(src, out_dir, opt, ffmpeg)
    if ext == ".tgs":
        return convert_tgs(src, out_dir, opt, ffmpeg)
    raise RuntimeError(f"不支持的格式: {ext}")


# ----------------------------------------------------------------- Telegram
def parse_pack_name(link: str) -> str | None:
    link = link.strip()
    if not link:
        return None
    m = re.search(r"(?:addstickers|addemoji)/([A-Za-z0-9_]+)", link)
    if m:
        return m.group(1)
    m = re.search(r"[?&]set=([A-Za-z0-9_]+)", link)
    if m:
        return m.group(1)
    if re.fullmatch(r"[A-Za-z0-9_]+", link):
        return link
    return None


def looks_like_tg_link(text: str) -> bool:
    low = text.lower()
    return ("addstickers/" in low) or ("addemoji/" in low) or ("addstickers?set=" in low)


def _normalize_proxy(p: str) -> str:
    p = p.strip()
    if p and "://" not in p:
        p = "http://" + p
    return p


def get_system_proxies() -> tuple[dict[str, str], str]:
    proxies: dict[str, str] = {}
    source = "直连"

    get_reg = getattr(urllib.request, "getproxies_registry", None)
    if callable(get_reg):
        try:
            reg = get_reg() or {}
        except Exception:  # noqa: BLE001
            reg = {}
        for scheme in ("http", "https"):
            val = (reg.get(scheme) or "").strip()
            if val:
                proxies[scheme] = _normalize_proxy(val)
        if proxies:
            source = "系统代理"

    try:
        env = urllib.request.getproxies_environment() or {}
    except Exception:  # noqa: BLE001
        env = {}

    env_used = False
    for scheme in ("http", "https"):
        val = (env.get(scheme) or "").strip()
        if val:
            proxies[scheme] = _normalize_proxy(val)
            env_used = True
    if not proxies and env.get("all"):
        val = _normalize_proxy(env["all"])
        proxies["http"] = val
        proxies["https"] = val
        env_used = True
    if env_used:
        source = "环境变量代理"

    return proxies, source


def detect_system_proxy() -> str:
    proxies, _ = get_system_proxies()
    return proxies.get("https") or proxies.get("http") or ""


class TelegramClient:
    def __init__(self, token: str, proxy: str = ""):
        self.token = token.strip()
        proxy = proxy.strip()
        if proxy:
            proxy = _normalize_proxy(proxy)
            self._check_proxy_scheme(proxy)
            self.proxies = {"http": proxy, "https": proxy}
            self.proxy_source = "手动代理"
            self.effective_proxy = proxy
        else:
            proxies, source = get_system_proxies()
            for v in proxies.values():
                self._check_proxy_scheme(v)
            self.proxies = proxies
            self.proxy_source = source
            self.effective_proxy = proxies.get("https") or proxies.get("http") or ""
        handler = urllib.request.ProxyHandler(self.proxies)
        self.opener = urllib.request.build_opener(handler)

    @staticmethod
    def _check_proxy_scheme(proxy: str):
        if proxy.lower().startswith("socks"):
            raise RuntimeError(
                f"当前桌面端 urllib 暂不支持 SOCKS 代理（{proxy}），请改填代理软件的 HTTP 混合端口"
                "（例如 127.0.0.1:7890 或 127.0.0.1:7990）"
            )

    def proxy_desc(self) -> str:
        if self.effective_proxy:
            return f"{self.proxy_source} {self.effective_proxy}"
        return "直连（未检测到系统代理）"

    def _format_net_error(self, e: Exception) -> str:
        reason = getattr(e, "reason", e)
        safe_e = redact_secrets(str(e))
        low = f"{safe_e} {reason}".lower()
        pdesc = self.proxy_desc()

        if isinstance(reason, ssl.SSLError) or isinstance(e, ssl.SSLError) or "ssl" in low:
            return f"SSL/TLS 连接失败（{pdesc}），请检查代理节点是否正常或系统时间是否准确 | 详情: {safe_e}"
        if (isinstance(reason, (TimeoutError, socket.timeout))
                or isinstance(e, (TimeoutError, socket.timeout))
                or "10060" in low or "timed out" in low):
            if self.effective_proxy:
                return f"连接 Telegram 超时（{pdesc}），请确认代理节点可用且能访问 api.telegram.org | 详情: {safe_e}"
            return f"连接 Telegram 超时（{pdesc}），中国大陆网络请开启代理软件或手动填写代理地址 | 详情: {safe_e}"
        if isinstance(reason, ConnectionRefusedError) or "10061" in low or "refused" in low:
            return f"无法连接到代理服务器（{pdesc}，连接被拒绝），请确认代理软件已启动且端口号正确 | 详情: {safe_e}"
        if isinstance(reason, socket.gaierror) or "11001" in low or "getaddrinfo" in low:
            return f"域名解析失败（{pdesc}），请检查网络连接或代理地址是否填写正确 | 详情: {safe_e}"
        if (isinstance(reason, (ConnectionResetError, http.client.RemoteDisconnected))
                or isinstance(e, (ConnectionResetError, http.client.RemoteDisconnected))
                or "10054" in low):
            return f"连接被意外中断（{pdesc}），请检查代理节点是否稳定后重试 | 详情: {safe_e}"
        return f"网络请求失败（{pdesc}）| 详情: {safe_e}"

    def _get(self, url: str, timeout: int = 30):
        req = urllib.request.Request(url, headers={"User-Agent": "TGStickerConverter/1.2"})
        try:
            return self.opener.open(req, timeout=timeout)
        except urllib.error.HTTPError:
            raise
        except (urllib.error.URLError, TimeoutError, socket.timeout, ssl.SSLError,
                http.client.HTTPException, OSError) as e:
            raise RuntimeError(self._format_net_error(e)) from e

    def api(self, method: str, **params):
        url = f"https://api.telegram.org/bot{self.token}/{method}"
        if params:
            url += "?" + urllib.parse.urlencode(params)
        try:
            with self._get(url) as r:
                data = json.load(r)
        except urllib.error.HTTPError as e:
            try:
                data = json.load(e)
            except Exception:  # noqa: BLE001
                raise RuntimeError(f"Telegram API 返回错误 HTTP {e.code} {e.reason}") from e
        except json.JSONDecodeError as e:
            raise RuntimeError(f"Telegram 返回数据解析失败（可能被代理拦截）：{e}") from e
        if not data.get("ok"):
            desc = redact_secrets(data.get("description", str(data)))
            if "Unauthorized" in desc:
                desc = f"Bot Token 无效（{desc}），请检查是否复制完整"
            elif "Not Found" in desc and method != "getStickerSet":
                desc = f"Bot Token 格式有误或不存在（{desc}），请检查是否完整复制"
            elif "STICKERSET_INVALID" in desc:
                desc = f"贴纸包不存在或已失效（{desc}），请检查链接是否正确"
            raise RuntimeError(desc)
        return data["result"]

    def get_me(self):
        return self.api("getMe")

    def get_sticker_set(self, name: str):
        return self.api("getStickerSet", name=name)

    def download(self, file_id: str, dst: Path, retries: int = 1):
        info = self.api("getFile", file_id=file_id)
        url = f"https://api.telegram.org/file/bot{self.token}/{info['file_path']}"
        last_err: Exception | None = None
        for attempt in range(retries + 1):
            try:
                with self._get(url, timeout=60) as r, open(dst, "wb") as f:
                    shutil.copyfileobj(r, f)
                return
            except urllib.error.HTTPError as e:
                if dst.exists():
                    dst.unlink(missing_ok=True)
                raise RuntimeError(f"下载文件失败：HTTP {e.code} {e.reason}") from e
            except Exception as e:  # noqa: BLE001
                if dst.exists():
                    dst.unlink(missing_ok=True)
                last_err = e
                if attempt < retries:
                    time.sleep(0.6)
        assert last_err is not None
        raise last_err


def download_pack(
    client: TelegramClient,
    name: str,
    out_root: Path,
    opt: Options,
    ffmpeg: str | None,
    log: Callable[[str], None],
    progress: Callable[[int, int], None],
    stop=lambda: False,
    keep_raw: bool = False,
    raw_root: Path | None = None,
    errors: list[str] | None = None,
):
    s = client.get_sticker_set(name)
    stickers = s["stickers"]
    pack_folder = safe_name(s.get("title") or name)
    root = out_root / pack_folder
    root.mkdir(parents=True, exist_ok=True)
    if keep_raw and raw_root is not None:
        raw = raw_root / pack_folder
        cleanup_raw = False
    else:
        raw = root / "_raw"
        cleanup_raw = not keep_raw
    raw.mkdir(parents=True, exist_ok=True)

    log(f"📦 贴纸包「{s.get('title')}」共 {len(stickers)} 张 → {root}")
    if keep_raw:
        log(f"💾 同时保留原始文件 → {raw}")

    ok = fail = 0
    for i, st in enumerate(stickers, 1):
        if stop():
            log("⏹ 已取消")
            break
        ext = ".tgs" if st.get("is_animated") else ".webm" if st.get("is_video") else ".webp"
        src = raw / f"{i:03d}{ext}"
        try:
            if not src.exists():
                client.download(st["file_id"], src)
            out = convert_file(src, root, opt, ffmpeg)
            ok += 1
            log(f"  [{i:03d}] {st.get('emoji', '')} → {out.name}  ({format_size(out.stat().st_size)})")
        except Exception as e:  # noqa: BLE001
            fail += 1
            safe_e = redact_secrets(str(e))
            msg = f"[{name} #{i:03d}] {safe_e}"
            if errors is not None:
                errors.append(msg)
            log(f"  [{i:03d}] ❌ {safe_e}")
        progress(i, len(stickers))
    if cleanup_raw:
        shutil.rmtree(raw, ignore_errors=True)
    return root, ok, fail
