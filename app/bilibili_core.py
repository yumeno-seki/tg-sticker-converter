"""B 站公开视频解析、官方扫码登录与视频/纯音频下载模块（Windows 桌面端 v1.2）"""
from __future__ import annotations

import hashlib
import json
import os
import re
import shutil
import subprocess
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from typing import Callable

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
REFERER = "https://www.bilibili.com/"
NO_WINDOW = 0x08000000 if os.name == "nt" else 0

MIXIN_KEY_ENC_TAB = [
    46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
    27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
    37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
    22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
]

BV_RE = re.compile(r"BV[0-9A-Za-z]{10}")
AV_RE = re.compile(r"(?i)\bav(\d{4,12})\b")
SHORT_URL_RE = re.compile(r"https?://(?:b23\.tv|bili2233\.cn|acg\.tv)/[A-Za-z0-9_-]+")
BILI_URL_RE = re.compile(r"https?://(?:www\.|m\.)?bilibili\.com/video/[^\s\u3000]+")
WBI_FILTER_RE = re.compile(r"[!'()*]")

QN_LABELS = {
    127: "8K 超高清",
    126: "杜比视界",
    125: "HDR 真彩",
    120: "4K 超清",
    116: "1080P60 高帧率",
    112: "1080P+ 高码率",
    80: "1080P 高清",
    64: "720P 高清",
    32: "480P 清晰",
    16: "360P 流畅",
}

AUDIO_ID_LABELS = {
    30251: "Hi-Res 无损原音",
    30250: "杜比全景声",
    30280: "高音质 192K",
    30232: "标准音质 132K",
    30216: "省流音质 64K",
}

AUDIO_FORMATS = [
    ("m4a", "M4A 原声（无损封装 · 体积小）"),
    ("mp3", "MP3 320K（全平台高兼容）"),
    ("flac", "FLAC 无损（高保真）"),
    ("wav", "WAV 通用（无压缩）"),
]

_cached_mixin_key: str | None = None
_cached_mixin_at: float = 0.0

# 显式使用直连访问国内 B 站接口，避免用户系统代理节点拉慢或拦截 B 站 CDN
_direct_opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def looks_like_bilibili_input(raw: str) -> bool:
    t = raw.strip()
    if not t:
        return False
    return bool(
        BV_RE.search(t) or SHORT_URL_RE.search(t) or BILI_URL_RE.search(t) or AV_RE.search(t)
    )


def extract_preview_label(raw: str) -> str | None:
    t = raw.strip()
    m = BV_RE.search(t)
    if m:
        return m.group(0)
    m = SHORT_URL_RE.search(t)
    if m:
        return m.group(0).replace("https://", "").replace("http://", "")
    m = AV_RE.search(t)
    if m:
        return f"av{m.group(1)}"
    return None


def format_duration(seconds: int) -> str:
    s = max(0, int(seconds))
    h, rem = divmod(s, 3600)
    m, sec = divmod(rem, 60)
    return f"{h}:{m:02d}:{sec:02d}" if h else f"{m:02d}:{sec:02d}"


def format_count(n: int) -> str:
    if n >= 100_000_000:
        return f"{n / 100_000_000:.1f}亿"
    if n >= 10_000:
        return f"{n / 10_000:.1f}万"
    return str(n)


def build_cookie_header(raw_cookie: str) -> str | None:
    clean = raw_cookie.strip()
    if not clean:
        return None
    if "SESSDATA=" in clean or "sessdata=" in clean:
        return clean
    return f"SESSDATA={clean}"


def normalize_auth_cookie(raw_cookie: str) -> str:
    keep = {"SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5"}
    found: dict[str, str] = {}
    for seg in raw_cookie.split(";"):
        p = seg.strip()
        if "=" in p:
            k, v = p.split("=", 1)
            k, v = k.strip(), v.strip()
            if k in keep and v:
                found[k] = v
    if "SESSDATA" in found:
        return "; ".join(f"{k}={v}" for k, v in found.items())
    return raw_cookie.strip()


def _make_req(url: str, cookie: str = "") -> urllib.request.Request:
    headers = {
        "User-Agent": USER_AGENT,
        "Referer": REFERER,
        "Origin": "https://www.bilibili.com",
    }
    ck = build_cookie_header(cookie)
    if ck:
        headers["Cookie"] = ck
    return urllib.request.Request(url, headers=headers)


def _get_json(url: str, cookie: str = "", timeout: int = 20) -> dict:
    req = _make_req(url, cookie)
    try:
        with _direct_opener.open(req, timeout=timeout) as r:
            return json.loads(r.read().decode("utf-8", errors="replace"))
    except urllib.error.HTTPError as e:
        raise RuntimeError(f"B 站接口返回 HTTP {e.code} {e.reason}") from e
    except Exception as e:
        raise RuntimeError(f"请求 B 站接口失败：{e}") from e


# ----------------------------------------------------------------- 账号与扫码登录
def fetch_account_info(cookie: str) -> dict | None:
    if not cookie.strip():
        return None
    nav = _get_json("https://api.bilibili.com/x/web-interface/nav", cookie)
    data = nav.get("data") or {}
    if not data.get("isLogin"):
        return None
    face = data.get("face") or ""
    if face.startswith("http://"):
        face = "https://" + face[len("http://"):]
    is_vip = data.get("vipStatus", 0) == 1
    vip_label = (data.get("vip_label") or {}).get("text") or ("大会员" if is_vip else "正式会员")
    return {
        "mid": int(data.get("mid", 0)),
        "uname": data.get("uname") or "B站用户",
        "face": face,
        "is_vip": is_vip,
        "vip_label": vip_label,
    }


def create_qr_login() -> dict:
    res = _get_json("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")
    if res.get("code") != 0:
        raise RuntimeError(f"获取登录二维码失败：{res.get('message', '未知错误')}")
    data = res["data"]
    return {"url": data["url"], "qrcode_key": data["qrcode_key"]}


def poll_qr_login(qrcode_key: str) -> dict:
    qs = urllib.parse.urlencode({"qrcode_key": qrcode_key})
    req = _make_req(f"https://passport.bilibili.com/x/passport-login/web/qrcode/poll?{qs}")
    with _direct_opener.open(req, timeout=15) as r:
        set_cookies = r.headers.get_all("Set-Cookie") or []
        body = json.loads(r.read().decode("utf-8", errors="replace"))
    data = body.get("data") or {}
    code = data.get("code", -1)
    if code == 86101:
        return {"status": "WAITING", "message": "请打开手机 B 站 App 扫一扫二维码…", "cookie": None}
    if code == 86090:
        return {"status": "SCANNED", "message": "已扫码，请在手机 B 站 App 点击「确认登录」", "cookie": None}
    if code == 86038:
        return {"status": "EXPIRED", "message": "二维码已过期，请点击刷新", "cookie": None}
    if code == 0:
        keep = {"SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5"}
        found: dict[str, str] = {}
        for sc in set_cookies:
            pair = sc.split(";", 1)[0].strip()
            if "=" in pair:
                k, v = pair.split("=", 1)
                if k.strip() in keep and v.strip():
                    found[k.strip()] = v.strip()
        cb_url = data.get("url") or ""
        if "SESSDATA" not in found and cb_url:
            parsed = urllib.parse.urlparse(cb_url)
            q = urllib.parse.parse_qs(parsed.query)
            for k in keep:
                if q.get(k):
                    found[k] = q[k][0]
        final_ck = "; ".join(f"{k}={v}" for k, v in found.items())
        if "SESSDATA=" not in final_ck:
            return {"status": "ERROR", "message": "登录成功但未能提取 SESSDATA，请重试", "cookie": None}
        return {"status": "SUCCESS", "message": "登录成功！", "cookie": final_ck}
    return {"status": "ERROR", "message": data.get("message") or f"状态异常({code})", "cookie": None}


# ----------------------------------------------------------------- WBI 签名与视频解析
def _get_mixin_key(cookie: str = "") -> str:
    global _cached_mixin_key, _cached_mixin_at
    now = time.time()
    if _cached_mixin_key and (now - _cached_mixin_at) < 1500:
        return _cached_mixin_key
    nav = _get_json("https://api.bilibili.com/x/web-interface/nav", cookie)
    wbi = (nav.get("data") or {}).get("wbi_img") or {}
    img_key = (wbi.get("img_url") or "").rsplit("/", 1)[-1].split(".")[0]
    sub_key = (wbi.get("sub_url") or "").rsplit("/", 1)[-1].split(".")[0]
    raw = img_key + sub_key
    if len(raw) < 64:
        raise RuntimeError("获取 B 站 WBI 签名密钥失败")
    key = "".join(raw[i] for i in MIXIN_KEY_ENC_TAB[:32])
    _cached_mixin_key = key
    _cached_mixin_at = now
    return key


def _sign_wbi(params: dict[str, str], mixin_key: str) -> str:
    clean = {k: WBI_FILTER_RE.sub("", str(v)) for k, v in params.items()}
    clean["wts"] = str(int(time.time()))
    sorted_items = sorted(clean.items())
    query = urllib.parse.urlencode(sorted_items, quote_via=urllib.parse.quote)
    w_rid = hashlib.md5((query + mixin_key).encode("utf-8")).hexdigest()
    return f"{query}&w_rid={w_rid}"


def _resolve_video_id(raw_input: str) -> tuple[str | None, int | None]:
    t = raw_input.strip()
    m = BV_RE.search(t)
    if m:
        return m.group(0), None
    m = AV_RE.search(t)
    if m:
        return None, int(m.group(1))
    m = SHORT_URL_RE.search(t) or BILI_URL_RE.search(t)
    if not m:
        raise RuntimeError("未识别到有效的 B 站视频链接、BV 号或 b23.tv 短链")
    req = _make_req(m.group(0))
    with _direct_opener.open(req, timeout=20) as r:
        final_url = r.geturl()
        m2 = BV_RE.search(final_url)
        if m2:
            return m2.group(0), None
        m2 = AV_RE.search(final_url)
        if m2:
            return None, int(m2.group(1))
        html = r.read(120_000).decode("utf-8", errors="ignore")
        m2 = BV_RE.search(html)
        if m2:
            return m2.group(0), None
    raise RuntimeError("短链接未能解析出 BV 号（暂仅支持普通投稿视频，不含番剧/直播）")


def _codec_priority(codecs: str) -> int:
    c = (codecs or "").lower()
    if c.startswith("avc"):
        return 0
    if c.startswith(("hvc", "hev")):
        return 1
    if c.startswith("av01"):
        return 2
    return 3


def fetch_streams_for_cid(bvid: str, cid: int, cookie: str = "") -> dict:
    mixin_key = _get_mixin_key(cookie)
    has_cookie = bool(cookie.strip())
    result_map: dict[int, dict] = {}
    audio_options: list[dict] = []
    accept_labels: dict[int, str] = {}

    # 1. DASH 流（含全部视频画质 + 全档位音轨 + 可选 Hi-Res 无损）
    dash_qs = _sign_wbi(
        {"bvid": bvid, "cid": str(cid), "qn": "127", "fnval": "4048", "fnver": "0", "fourk": "1"},
        mixin_key,
    )
    try:
        dash_json = _get_json(f"https://api.bilibili.com/x/player/wbi/playurl?{dash_qs}", cookie)
    except Exception:
        dash_json = None

    if dash_json and dash_json.get("code") == 0:
        d = dash_json.get("data") or {}
        for qn, desc in zip(d.get("accept_quality") or [], d.get("accept_description") or []):
            accept_labels[int(qn)] = str(desc)
        dash = d.get("dash") or {}

        flac_audio = (dash.get("flac") or {}).get("audio")
        if isinstance(flac_audio, dict):
            u = flac_audio.get("baseUrl") or flac_audio.get("base_url") or ""
            if u:
                audio_options.append({
                    "id": int(flac_audio.get("id", 30251)),
                    "label": "Hi-Res 无损原音",
                    "bandwidth": int(flac_audio.get("bandwidth", 0)),
                    "audio_url": u,
                    "backups": flac_audio.get("backupUrl") or flac_audio.get("backup_url") or [],
                    "is_flac": True,
                })

        seen_aid: set[int] = set()
        for a in dash.get("audio") or []:
            aid = int(a.get("id", 0))
            if aid in seen_aid:
                continue
            seen_aid.add(aid)
            u = a.get("baseUrl") or a.get("base_url") or ""
            if not u:
                continue
            bw = int(a.get("bandwidth", 0))
            kbps = max(32, bw // 1000)
            audio_options.append({
                "id": aid,
                "label": AUDIO_ID_LABELS.get(aid, f"音频 {kbps}K"),
                "bandwidth": bw,
                "audio_url": u,
                "backups": a.get("backupUrl") or a.get("backup_url") or [],
                "is_flac": False,
            })

        audio_options.sort(key=lambda x: (x["is_flac"], x["id"], x["bandwidth"]), reverse=True)
        best_aac = next((a for a in audio_options if not a["is_flac"]), audio_options[0] if audio_options else None)

        by_qn: dict[int, list[dict]] = {}
        for v in dash.get("video") or []:
            by_qn.setdefault(int(v.get("id", 0)), []).append(v)

        for qn, items in by_qn.items():
            chosen = min(items, key=lambda x: _codec_priority(x.get("codecs", "")))
            v_url = chosen.get("baseUrl") or chosen.get("base_url") or ""
            if not v_url:
                continue
            codecs = (chosen.get("codecs") or "").lower()
            codec_tag = (
                "H.264" if codecs.startswith("avc")
                else "HEVC" if codecs.startswith(("hvc", "hev"))
                else "AV1" if codecs.startswith("av01")
                else ""
            )
            result_map[qn] = {
                "qn": qn,
                "label": accept_labels.get(qn) or QN_LABELS.get(qn, f"{qn}P"),
                "mode": "DASH",
                "video_url": v_url,
                "video_backups": chosen.get("backupUrl") or chosen.get("backup_url") or [],
                "audio_url": best_aac["audio_url"] if best_aac else None,
                "audio_backups": best_aac["backups"] if best_aac else [],
                "codec_label": codec_tag,
            }

    # 2. 免登录补齐 720P 直链 MP4
    if not has_cookie or 64 not in result_map:
        mp4_qs = _sign_wbi(
            {
                "bvid": bvid, "cid": str(cid), "qn": "64", "fnval": "1",
                "fnver": "0", "fourk": "0", "platform": "html5", "high_quality": "1",
            },
            mixin_key,
        )
        try:
            mp4_json = _get_json(f"https://api.bilibili.com/x/player/wbi/playurl?{mp4_qs}", cookie)
        except Exception:
            mp4_json = None
        if mp4_json and mp4_json.get("code") == 0:
            d = mp4_json.get("data") or {}
            actual_qn = int(d.get("quality", 64))
            durl = d.get("durl") or []
            if durl and actual_qn not in result_map:
                first = durl[0]
                u = first.get("url") or ""
                if u:
                    result_map[actual_qn] = {
                        "qn": actual_qn,
                        "label": QN_LABELS.get(actual_qn, f"{actual_qn}P") + "（直链）",
                        "mode": "MP4_DIRECT",
                        "video_url": u,
                        "video_backups": first.get("backup_url") or [],
                        "audio_url": None,
                        "audio_backups": [],
                        "codec_label": "MP4",
                    }

    qualities = sorted(result_map.values(), key=lambda x: x["qn"], reverse=True)
    if not qualities and not audio_options:
        raise RuntimeError("未能获取到可下载的音视频流（可能是大会员/充电专属视频，请先扫码登录 B 站账号）")

    locked = [
        desc for qn, desc in sorted(accept_labels.items(), key=lambda kv: kv[0], reverse=True)
        if qn not in result_map and qn >= 80
    ]
    return {"qualities": qualities, "audio_options": audio_options, "locked_high_qualities": locked}


def fetch_video_info(raw_input: str, cookie: str = "", target_cid: int | None = None) -> dict:
    bvid_in, aid_in = _resolve_video_id(raw_input)
    if bvid_in:
        view_url = f"https://api.bilibili.com/x/web-interface/view?bvid={bvid_in}"
    else:
        view_url = f"https://api.bilibili.com/x/web-interface/view?aid={aid_in}"
    view = _get_json(view_url, cookie)
    if view.get("code") != 0:
        raise RuntimeError(f"获取视频信息失败（code={view.get('code')}）：{view.get('message', '未知错误')}")
    d = view["data"]
    bvid = d["bvid"]
    pic = d.get("pic") or ""
    if pic.startswith("http://"):
        pic = "https://" + pic[len("http://"):]
    owner = d.get("owner") or {}
    stat = d.get("stat") or {}
    total_dur = int(d.get("duration", 0))

    pages = []
    for idx, p in enumerate(d.get("pages") or [], 1):
        pages.append({
            "page": int(p.get("page", idx)),
            "cid": int(p["cid"]),
            "part_title": p.get("part") or f"P{idx}",
            "duration": int(p.get("duration", total_dur)),
        })
    if not pages:
        pages = [{"page": 1, "cid": int(d["cid"]), "part_title": d.get("title", bvid), "duration": total_dur}]

    active_cid = target_cid if any(p["cid"] == target_cid for p in pages) else pages[0]["cid"]
    active_page = next((p for p in pages if p["cid"] == active_cid), pages[0])
    bundle = fetch_streams_for_cid(bvid, active_cid, cookie)
    return {
        "bvid": bvid,
        "aid": int(d.get("aid", 0)),
        "title": d.get("title") or bvid,
        "cover_url": pic,
        "owner_name": owner.get("name") or "UP主",
        "duration": active_page["duration"],
        "view": int(stat.get("view", 0)),
        "like": int(stat.get("like", 0)),
        "pages": pages,
        "selected_cid": active_cid,
        "qualities": bundle["qualities"],
        "audio_options": bundle["audio_options"],
        "locked_high_qualities": bundle["locked_high_qualities"],
    }


# ----------------------------------------------------------------- 流下载与 FFmpeg 封装
def download_stream(
    primary_url: str,
    backups: list[str],
    dst: Path,
    cookie: str = "",
    on_progress: Callable[[int, int], None] | None = None,
    stop: Callable[[], bool] = lambda: False,
) -> None:
    urls = [primary_url] + list(backups or [])
    last_err: Exception | None = None
    for url in urls:
        if stop():
            raise RuntimeError("任务已取消")
        try:
            dst.parent.mkdir(parents=True, exist_ok=True)
            req = _make_req(url, cookie)
            with _direct_opener.open(req, timeout=45) as resp:
                total = int(resp.headers.get("Content-Length") or -1)
                done = 0
                last_cb = 0.0
                with open(dst, "wb") as f:
                    while True:
                        if stop():
                            raise RuntimeError("任务已取消")
                        chunk = resp.read(128 * 1024)
                        if not chunk:
                            break
                        f.write(chunk)
                        done += len(chunk)
                        now = time.time()
                        if on_progress and (now - last_cb >= 0.12 or (total > 0 and done >= total)):
                            last_cb = now
                            on_progress(done, total)
            if dst.exists() and dst.stat().st_size > 0:
                return
            raise RuntimeError("下载文件为空")
        except Exception as e:
            if dst.exists():
                dst.unlink(missing_ok=True)
            if stop():
                raise
            last_err = e
    raise last_err or RuntimeError("下载流失败")


def fetch_bytes(url: str) -> bytes:
    with _direct_opener.open(_make_req(url), timeout=20) as r:
        return r.read()


def mux_dash_to_mp4(ffmpeg: str, video_file: Path, audio_file: Path, out_mp4: Path) -> None:
    cmd = [
        ffmpeg, "-v", "error", "-y",
        "-i", str(video_file),
        "-i", str(audio_file),
        "-c", "copy",
        "-movflags", "+faststart",
        str(out_mp4),
    ]
    r = subprocess.run(
        cmd, capture_output=True, text=True, encoding="utf-8",
        errors="replace", creationflags=NO_WINDOW,
    )
    if r.returncode != 0 or not out_mp4.exists() or out_mp4.stat().st_size == 0:
        out_mp4.unlink(missing_ok=True)
        lines = (r.stderr or "").strip().splitlines()
        raise RuntimeError(f"FFmpeg 音视频封装失败：{lines[-1] if lines else '未知错误'}")


def export_audio_file(
    ffmpeg: str,
    audio_file: Path,
    out_file: Path,
    fmt: str,
    title: str,
    artist: str,
    source_is_flac: bool = False,
) -> None:
    fmt = fmt.lower()
    if fmt == "m4a":
        codec = ["-c:a", "aac", "-b:a", "256k"] if source_is_flac else ["-c:a", "copy"]
        cmd = [
            ffmpeg, "-v", "error", "-y", "-i", str(audio_file), "-vn",
            *codec, "-movflags", "+faststart",
            "-metadata", f"title={title}", "-metadata", f"artist={artist}",
            str(out_file),
        ]
    elif fmt == "mp3":
        cmd = [
            ffmpeg, "-v", "error", "-y", "-i", str(audio_file), "-vn",
            "-c:a", "libmp3lame", "-b:a", "320k",
            "-metadata", f"title={title}", "-metadata", f"artist={artist}",
            str(out_file),
        ]
    elif fmt == "flac":
        codec = ["-c:a", "copy"] if source_is_flac else ["-c:a", "flac"]
        cmd = [
            ffmpeg, "-v", "error", "-y", "-i", str(audio_file), "-vn",
            *codec,
            "-metadata", f"title={title}", "-metadata", f"artist={artist}",
            str(out_file),
        ]
    elif fmt == "wav":
        cmd = [
            ffmpeg, "-v", "error", "-y", "-i", str(audio_file), "-vn",
            "-c:a", "pcm_s16le",
            "-metadata", f"title={title}", "-metadata", f"artist={artist}",
            str(out_file),
        ]
    else:
        raise RuntimeError(f"不支持的音频格式：{fmt}")

    r = subprocess.run(
        cmd, capture_output=True, text=True, encoding="utf-8",
        errors="replace", creationflags=NO_WINDOW,
    )
    if r.returncode != 0 or not out_file.exists() or out_file.stat().st_size == 0:
        out_file.unlink(missing_ok=True)
        if fmt == "m4a" and not source_is_flac:
            shutil.copy2(audio_file, out_file)
            return
        lines = (r.stderr or "").strip().splitlines()
        raise RuntimeError(f"音频导出失败：{lines[-1] if lines else '未知错误'}")
