"""
Telegram 贴纸包批量下载 + 转换为 QQ 可用格式
  静态 .webp  -> .png（无损，保留透明）
  视频 .webm  -> .gif（默认 300px / 15fps，保留透明）
  动态 .tgs   -> .gif（需要 pip install lottie[gif]，未安装则跳过并保留原文件）

用法:
  python tg_sticker_convert.py <贴纸包链接或名称> [--size 300] [--fps 15]
Token 读取顺序: 环境变量 TG_BOT_TOKEN -> 同目录 token.txt
代理: 自动使用系统环境变量 HTTPS_PROXY / HTTP_PROXY
"""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent


def load_token() -> str:
    tok = os.environ.get("TG_BOT_TOKEN", "").strip()
    if not tok and (HERE / "token.txt").exists():
        tok = (HERE / "token.txt").read_text(encoding="utf-8").strip()
    if not tok:
        sys.exit("未找到 Bot Token：请设置环境变量 TG_BOT_TOKEN 或在脚本目录创建 token.txt")
    return tok


def api(token: str, method: str, **params):
    q = urllib.parse.urlencode(params)
    url = f"https://api.telegram.org/bot{token}/{method}?{q}"
    with urllib.request.urlopen(url, timeout=30) as r:
        data = json.load(r)
    if not data.get("ok"):
        raise RuntimeError(f"{method} 失败: {data}")
    return data["result"]


def download(token: str, file_id: str, dst: Path):
    info = api(token, "getFile", file_id=file_id)
    url = f"https://api.telegram.org/file/bot{token}/{info['file_path']}"
    with urllib.request.urlopen(url, timeout=60) as r, open(dst, "wb") as f:
        shutil.copyfileobj(r, f)


def safe_name(s: str) -> str:
    return re.sub(r'[\\/:*?"<>|]+', "_", s).strip() or "stickers"


def webp_to_png(src: Path, dst: Path):
    im = Image.open(src)
    if getattr(im, "is_animated", False):  # 少数动态 webp 转 gif
        dst = dst.with_suffix(".gif")
        frames, durs = [], []
        for i in range(im.n_frames):
            im.seek(i)
            frames.append(im.convert("RGBA"))
            durs.append(im.info.get("duration", 66))
        frames[0].save(dst, save_all=True, append_images=frames[1:], duration=durs,
                       loop=0, disposal=2)
        return dst
    im.convert("RGBA").save(dst, optimize=True)
    return dst


def webm_to_gif(src: Path, dst: Path, size: int, fps: int):
    vf = (f"[0:v]fps={fps},scale='min({size},iw)':-1:flags=lanczos,format=rgba,split[a][b];"
          "[a]palettegen=reserve_transparent=1:stats_mode=diff[p];"
          "[b][p]paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle:alpha_threshold=128")
    cmd = ["ffmpeg", "-v", "error", "-y", "-c:v", "libvpx-vp9", "-i", str(src),
           "-filter_complex", vf, "-loop", "0", str(dst)]
    subprocess.run(cmd, check=True)
    return dst


def tgs_to_gif(src: Path, dst: Path, size: int, fps: int):
    try:
        from lottie.importers.core import import_tgs
        from lottie.exporters.gif import export_gif
    except ImportError:
        return None
    anim = import_tgs(str(src))
    scale = size / max(anim.width, anim.height)
    anim.scale(anim.width * scale, anim.height * scale)
    export_gif(anim, str(dst), skip_frames=max(1, round(anim.frame_rate / fps)))
    return dst


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("pack", help="贴纸包链接 (t.me/addstickers/xxx) 或名称")
    ap.add_argument("--size", type=int, default=300, help="动图最大边长，默认 300")
    ap.add_argument("--fps", type=int, default=15, help="动图帧率，默认 15")
    ap.add_argument("--out", default=str(HERE / "output"), help="输出根目录")
    a = ap.parse_args()

    name = a.pack.rstrip("/").split("/")[-1]
    token = load_token()
    s = api(token, "getStickerSet", name=name)
    stickers = s["stickers"]
    root = Path(a.out) / safe_name(s["title"])
    raw = root / "_raw"
    raw.mkdir(parents=True, exist_ok=True)
    print(f"贴纸包: {s['title']}  共 {len(stickers)} 张 -> {root}")

    ok, skipped, failed = 0, [], []
    for i, st in enumerate(stickers, 1):
        idx = f"{i:03d}"
        ext = ".tgs" if st["is_animated"] else ".webm" if st["is_video"] else ".webp"
        src = raw / f"{idx}{ext}"
        try:
            if not src.exists():
                download(token, st["file_id"], src)
            if ext == ".webp":
                out = webp_to_png(src, root / f"{idx}.png")
            elif ext == ".webm":
                out = webm_to_gif(src, root / f"{idx}.gif", a.size, a.fps)
            else:
                out = tgs_to_gif(src, root / f"{idx}.gif", a.size, a.fps)
                if out is None:
                    skipped.append(idx)
                    print(f"[{idx}] 跳过 .tgs（未安装 lottie）")
                    continue
            ok += 1
            print(f"[{idx}] {st.get('emoji', '')} -> {out.name} ({out.stat().st_size / 1024:.0f} KB)")
        except Exception as e:  # noqa: BLE001
            failed.append(idx)
            print(f"[{idx}] 失败: {e}")

    print(f"\n完成: 成功 {ok}，跳过 {len(skipped)}，失败 {len(failed)}")
    print(f"输出目录: {root}")


if __name__ == "__main__":
    main()
