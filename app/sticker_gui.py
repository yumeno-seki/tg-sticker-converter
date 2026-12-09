"""TG 贴纸转换器 v1.2 —— Windows 桌面图形界面（TG 贴纸 + B 站视频/纯音频下载 + 分类归档 + 微信体积压制）"""
from __future__ import annotations

import io
import json
import os
import queue
import shutil
import sys
import tempfile
import threading
import time
import tkinter as tk
import traceback
import webbrowser
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

from PIL import Image, ImageTk

import bilibili_core as bili
import sticker_core as core

try:
    from tkinterdnd2 import DND_FILES, TkinterDnD
    HAS_DND = True
except Exception:  # noqa: BLE001
    HAS_DND = False

try:
    import qrcode
    HAS_QR = True
except Exception:  # noqa: BLE001
    HAS_QR = False

APP_NAME = "TG 贴纸转换器"
VERSION = "1.2.0"
CFG_DIR = Path(os.environ.get("APPDATA", Path.home())) / "TGStickerConverter"
CFG_FILE = CFG_DIR / "config.json"

# 分类默认保存目录
DEFAULT_TG_IMG_DIR = Path.home() / "Pictures" / "TG贴纸转换"
DEFAULT_TG_RAW_DIR = Path.home() / "Downloads" / "TG贴纸原始文件"
DEFAULT_BILI_VIDEO_DIR = Path.home() / "Videos" / "B站下载" / "视频"
DEFAULT_BILI_AUDIO_DIR = Path.home() / "Music" / "B站下载" / "音频"
DEFAULT_BILI_COVER_DIR = Path.home() / "Pictures" / "B站下载" / "封面"

ACCENT = "#6C5CE7"
ACCENT_DARK = "#5343C6"
BILI_PINK = "#FB7299"
BILI_PINK_DARK = "#D64572"
BILI_BG_SOFT = "#FFF2F6"
BG = "#F6F5FC"
CARD = "#FFFFFF"
MUTED = "#6E6C84"
TEXT_MAIN = "#232136"
ERR_FG = "#C92A2A"
OK_FG = "#2B8A3E"

WECHAT_CAP_OPTIONS = [
    ("不限制", 0),
    ("≤ 1 MB（推荐微信）", 1024),
    ("≤ 500 KB（微信收藏）", 500),
]
WECHAT_LABEL_TO_KB = dict(WECHAT_CAP_OPTIONS)
WECHAT_KB_TO_LABEL = {kb: lbl for lbl, kb in WECHAT_CAP_OPTIONS}

BOT_HELP = (
    "通过链接下载 TG 贴纸需免费创建一个 Telegram Bot（仅读取公开贴纸包，不接触账号）：\n"
    "  1. 打开 @BotFather 发送 /newbot，按提示起名（用户名须以 bot 结尾）\n"
    "  2. 把返回的 Token（如 123456789:AAH...）粘贴到下方（仅保存本机，泄露可发 /revoke 重置）\n"
    "中国大陆网络需开启代理：留空将自动读取 Windows 系统代理，也可手动填写 HTTP 混合端口。"
)


def resource(name: str) -> Path:
    base = Path(getattr(sys, "_MEIPASS", Path(__file__).parent))
    return base / name


def load_cfg() -> dict:
    try:
        return json.loads(CFG_FILE.read_text(encoding="utf-8"))
    except Exception:  # noqa: BLE001
        return {}


def save_cfg(cfg: dict):
    try:
        CFG_DIR.mkdir(parents=True, exist_ok=True)
        CFG_FILE.write_text(json.dumps(cfg, ensure_ascii=False, indent=2), encoding="utf-8")
    except Exception:  # noqa: BLE001
        pass


def detect_proxy() -> str:
    return core.detect_system_proxy()


class App:
    def __init__(self):
        self.root = TkinterDnD.Tk() if HAS_DND else tk.Tk()
        self.root.title(f"{APP_NAME} v{VERSION}")
        self.root.geometry("920x835")
        self.root.minsize(820, 740)
        self.root.configure(bg=BG)
        try:
            self.root.iconbitmap(str(resource("icon.ico")))
        except Exception:  # noqa: BLE001
            pass

        self.cfg = load_cfg()
        self.ffmpeg = core.find_ffmpeg()
        self.files: list[Path] = []
        self.q: queue.Queue = queue.Queue()
        self.worker: threading.Thread | None = None
        self.cancel = False

        # B 站状态
        self.bili_cookie: str = (self.cfg.get("bili_cookie") or "").strip()
        self.bili_account: dict | None = self.cfg.get("bili_account") if self.bili_cookie else None
        self.bili_video: dict | None = None
        self.bili_cover_photo: ImageTk.PhotoImage | None = None
        self.bili_last_file: Path | None = None
        self.bili_last_is_video: bool = False

        # 剪贴板检测状态
        self._dismissed_clip: str = ""
        self._clip_pending: tuple[str, str, str] | None = None  # (kind, raw_text, label)

        self._style()
        self._build()
        self._refresh_proxy_hint()
        self._refresh_bili_account_ui()
        self._poll()

        self.log(f"✨ {APP_NAME} v{VERSION} 已就绪：TG 贴纸转 PNG/GIF（FFmpeg 调色板 + 微信压制）· B 站视频/纯音频下载")
        sys_p = detect_proxy()
        if sys_p:
            self.log(f"🌐 已检测到系统代理：{sys_p}")
        if not self.ffmpeg:
            self.log("⚠ 未找到 ffmpeg，视频贴纸转换与 B 站音视频封装将受限")
        if not HAS_DND:
            self.log("⚠ 拖放组件加载失败，请使用「添加文件」按钮")

        if self.bili_cookie:
            threading.Thread(target=self._verify_bili_account_bg, args=(True,), daemon=True).start()

        self.root.bind("<FocusIn>", self._on_focus_in)
        self.root.protocol("WM_DELETE_WINDOW", self._on_close)

    # ------------------------------------------------------------ 样式
    def _style(self):
        st = ttk.Style(self.root)
        try:
            st.theme_use("clam")
        except tk.TclError:
            pass
        font = ("Microsoft YaHei UI", 10)
        st.configure(".", font=font, background=BG)
        st.configure("TFrame", background=BG)
        st.configure("Card.TFrame", background=CARD)
        st.configure("BiliSoft.TFrame", background=BILI_BG_SOFT)
        st.configure("TLabel", background=BG, foreground=TEXT_MAIN)
        st.configure("Card.TLabel", background=CARD, foreground=TEXT_MAIN)
        st.configure("BiliSoft.TLabel", background=BILI_BG_SOFT, foreground=TEXT_MAIN)
        st.configure("BiliBold.TLabel", background=BILI_BG_SOFT, foreground=BILI_PINK_DARK,
                     font=("Microsoft YaHei UI", 10, "bold"))
        st.configure("Muted.TLabel", background=CARD, foreground=MUTED, font=("Microsoft YaHei UI", 9))
        st.configure("SubMuted.TLabel", background=BG, foreground=MUTED, font=("Microsoft YaHei UI", 9))
        st.configure("Title.TLabel", background=BG, font=("Microsoft YaHei UI", 16, "bold"),
                     foreground=TEXT_MAIN)
        st.configure("Sub.TLabel", background=BG, foreground=MUTED, font=("Microsoft YaHei UI", 9))
        st.configure("Status.TLabel", background=BG, foreground=TEXT_MAIN)
        st.configure("StatusErr.TLabel", background=BG, foreground=ERR_FG,
                     font=("Microsoft YaHei UI", 10, "bold"))
        st.configure("StatusOk.TLabel", background=BG, foreground=OK_FG,
                     font=("Microsoft YaHei UI", 10, "bold"))
        st.configure("TCheckbutton", background=CARD)
        st.configure("TRadiobutton", background=CARD)
        st.configure("TNotebook", background=BG, borderwidth=0)
        st.configure("TNotebook.Tab", padding=(14, 7), font=("Microsoft YaHei UI", 10, "bold"))
        st.map("TNotebook.Tab", background=[("selected", CARD)], foreground=[("selected", ACCENT)])

        st.configure("Accent.TButton", background=ACCENT, foreground="white",
                     font=("Microsoft YaHei UI", 10, "bold"), padding=(14, 6), borderwidth=0)
        st.map("Accent.TButton", background=[("active", ACCENT_DARK), ("disabled", "#B9B3EE")])

        st.configure("Bili.TButton", background=BILI_PINK, foreground="white",
                     font=("Microsoft YaHei UI", 10, "bold"), padding=(14, 6), borderwidth=0)
        st.map("Bili.TButton", background=[("active", BILI_PINK_DARK), ("disabled", "#F5B8C9")])

        st.configure("TButton", padding=(10, 5))
        st.configure("Small.TButton", padding=(7, 3), font=("Microsoft YaHei UI", 9))
        st.configure("Horizontal.TProgressbar", background=ACCENT, troughcolor="#E4E1F5",
                     borderwidth=0, thickness=10)
        st.configure("TLabelframe", background=CARD)
        st.configure("TLabelframe.Label", background=CARD, foreground=TEXT_MAIN,
                     font=("Microsoft YaHei UI", 10, "bold"))

    # ------------------------------------------------------------ 主布局
    def _build(self):
        r = self.root
        head = ttk.Frame(r, padding=(18, 12, 18, 4))
        head.pack(fill="x")
        title_row = ttk.Frame(head)
        title_row.pack(fill="x")
        ttk.Label(title_row, text=f"🐾 {APP_NAME}", style="Title.TLabel").pack(side="left")
        badge = tk.Label(
            title_row, text=f"v{VERSION}", bg="#EDE9FE", fg=ACCENT_DARK,
            font=("Microsoft YaHei UI", 9, "bold"), padx=7, pady=1,
        )
        badge.pack(side="left", padx=(8, 0), pady=(4, 0))
        ttk.Label(
            head,
            text="Telegram 贴纸转 QQ/微信 PNG & 透明 GIF（支持微信压制） · B 站高清视频 & 纯音频分类下载",
            style="Sub.TLabel",
        ).pack(anchor="w", pady=(2, 0))

        # 智能剪贴板横幅（检测到链接时才显示）
        self.clip_banner = tk.Frame(r, bg="#EDE9FE", padx=12, pady=7, highlightthickness=1, highlightbackground="#D3CBFA")
        self.clip_lbl = tk.Label(
            self.clip_banner, text="", bg="#EDE9FE", fg=ACCENT_DARK,
            font=("Microsoft YaHei UI", 9, "bold"), anchor="w",
        )
        self.clip_lbl.pack(side="left", fill="x", expand=True)
        self.clip_go_btn = ttk.Button(
            self.clip_banner, text="一键解析", style="Small.TButton",
            command=self._accept_clipboard_banner,
        )
        self.clip_go_btn.pack(side="right", padx=(6, 0))
        ttk.Button(
            self.clip_banner, text="忽略", style="Small.TButton",
            command=self._dismiss_clipboard_banner,
        ).pack(side="right")

        # 4 标签页
        nb = ttk.Notebook(r)
        nb.pack(fill="both", expand=False, padx=18, pady=(6, 6))
        self.nb = nb
        nb.add(self._tab_link(nb), text="  🔗 TG 贴纸下载  ")
        nb.add(self._tab_bilibili(nb), text="  📺 B站视频/音频  ")
        nb.add(self._tab_local(nb), text="  📁 本地转换  ")
        nb.add(self._tab_settings(nb), text="  ⚙ 分类路径与设置  ")
        nb.bind("<<NotebookTabChanged>>", lambda _e: self._on_tab_changed())

        # 底部状态条 + 进度条 + 运行日志
        bottom = ttk.Frame(r, padding=(18, 2, 18, 12))
        bottom.pack(fill="both", expand=True)

        bar = ttk.Frame(bottom)
        bar.pack(fill="x", pady=(0, 6))
        self.status = tk.StringVar(value="就绪")
        self.status_lbl = ttk.Label(bar, textvariable=self.status, style="Status.TLabel")
        self.status_lbl.pack(side="left", fill="x", expand=True)
        self.cancel_btn = ttk.Button(bar, text="取消任务", command=self._do_cancel, state="disabled")
        self.cancel_btn.pack(side="right")
        ttk.Button(bar, text="打开当前输出目录", command=self._open_active_out).pack(side="right", padx=6)

        self.pb = ttk.Progressbar(bottom, mode="determinate")
        self.pb.pack(fill="x", pady=(0, 6))

        log_bar = ttk.Frame(bottom)
        log_bar.pack(fill="x", pady=(0, 3))
        ttk.Label(log_bar, text="运行日志 / 报错详情（自动脱敏，右键可复制）", style="SubMuted.TLabel").pack(side="left")
        ttk.Button(log_bar, text="清空日志", style="Small.TButton", command=self._clear_log).pack(side="right")
        ttk.Button(log_bar, text="复制日志", style="Small.TButton", command=self._copy_all_log).pack(side="right", padx=(0, 6))

        log_wrap = ttk.Frame(bottom)
        log_wrap.pack(fill="both", expand=True)
        self.logbox = tk.Text(
            log_wrap, height=8, bg="#1A1A2B", fg="#E2E0F5", relief="flat",
            font=("Consolas", 9), padx=9, pady=7, wrap="word", insertbackground="white",
        )
        sb = ttk.Scrollbar(log_wrap, orient="vertical", command=self.logbox.yview)
        self.logbox.configure(yscrollcommand=sb.set)
        sb.pack(side="right", fill="y")
        self.logbox.pack(side="left", fill="both", expand=True)
        self.logbox.tag_configure("dim", foreground="#9694B5")
        self.logbox.tag_configure("err", foreground="#FF6B6B", font=("Consolas", 9, "bold"))
        self.logbox.tag_configure("warn", foreground="#FFD166")
        self.logbox.tag_configure("ok", foreground="#7EE787")
        self.logbox.configure(state="disabled")
        self._attach_log_menu(self.logbox)

    def _on_tab_changed(self):
        self._refresh_proxy_hint()
        self._update_bili_dest_hint()

    # ------------------------------------------------------------ 智能剪贴板检测
    def _on_focus_in(self, event):
        if event.widget is not self.root:
            return
        clip = self._clipboard_text().strip()
        if not clip or clip == self._dismissed_clip:
            return
        if core.looks_like_tg_link(clip):
            pack = core.parse_pack_name(clip)
            if pack:
                cur_links = self.links.get("1.0", "end-1c").strip()
                if clip == cur_links:
                    return
                self._show_clipboard_banner("tg", clip, f"📋 检测到剪贴板 TG 贴纸包：{pack}")
                return
        if bili.looks_like_bilibili_input(clip):
            lbl = bili.extract_preview_label(clip) or "B站视频"
            if clip == self.bili_input.get().strip():
                return
            if self.bili_video and lbl == self.bili_video.get("bvid"):
                return
            self._show_clipboard_banner("bili", clip, f"📺 检测到剪贴板 B 站视频：{lbl}")

    def _show_clipboard_banner(self, kind: str, raw: str, text: str):
        self._clip_pending = (kind, raw, text)
        if kind == "bili":
            self.clip_banner.configure(bg=BILI_BG_SOFT, highlightbackground="#F9C5D7")
            self.clip_lbl.configure(bg=BILI_BG_SOFT, fg=BILI_PINK_DARK, text=text)
        else:
            self.clip_banner.configure(bg="#EDE9FE", highlightbackground="#D3CBFA")
            self.clip_lbl.configure(bg="#EDE9FE", fg=ACCENT_DARK, text=text)
        if not self.clip_banner.winfo_ismapped():
            self.clip_banner.pack(fill="x", padx=18, pady=(2, 2), before=self.nb)

    def _dismiss_clipboard_banner(self):
        if self._clip_pending:
            self._dismissed_clip = self._clip_pending[1]
        self._clip_pending = None
        if self.clip_banner.winfo_ismapped():
            self.clip_banner.pack_forget()

    def _accept_clipboard_banner(self):
        if not self._clip_pending:
            return
        kind, raw, _ = self._clip_pending
        self._dismissed_clip = raw
        self._dismiss_clipboard_banner()
        if kind == "bili":
            self.nb.select(1)
            self.bili_input.set(raw)
            self._parse_bili_video()
        else:
            self.nb.select(0)
            self.links.delete("1.0", "end")
            self.links.insert("1.0", raw)

    # ------------------------------------------------------------ 右键菜单 & 剪贴板
    def _clipboard_text(self) -> str:
        try:
            return self.root.clipboard_get()
        except tk.TclError:
            return ""

    def _copy_to_clipboard(self, text: str):
        self.root.clipboard_clear()
        self.root.clipboard_append(text)
        self.root.update_idletasks()

    def _paste_into(self, widget, append_line: bool = False):
        text = self._clipboard_text()
        if not text:
            return
        widget.focus_set()
        if isinstance(widget, tk.Text):
            if append_line:
                cur = widget.get("1.0", "end-1c")
                if cur and not cur.endswith("\n"):
                    widget.insert("end", "\n")
                widget.insert("end", text.strip())
                widget.see("end")
            else:
                if widget.tag_ranges("sel"):
                    widget.delete("sel.first", "sel.last")
                widget.insert("insert", text)
                widget.see("insert")
        else:
            clean = text.replace("\r", " ").replace("\n", " ").strip()
            if widget.selection_present():
                widget.delete("sel.first", "sel.last")
            widget.insert("insert", clean)

    def _select_all(self, widget):
        widget.focus_set()
        if isinstance(widget, tk.Text):
            widget.tag_add("sel", "1.0", "end-1c")
            widget.mark_set("insert", "end-1c")
        else:
            widget.selection_range(0, "end")
            widget.icursor("end")
        return "break"

    def _clear_widget(self, widget):
        widget.focus_set()
        if isinstance(widget, tk.Text):
            widget.delete("1.0", "end")
        else:
            widget.delete(0, "end")

    def _copy_selection(self, widget):
        try:
            if isinstance(widget, tk.Text):
                if widget.tag_ranges("sel"):
                    self._copy_to_clipboard(widget.get("sel.first", "sel.last"))
            else:
                if widget.selection_present():
                    self._copy_to_clipboard(widget.selection_get())
        except tk.TclError:
            pass

    def _cut_selection(self, widget):
        self._copy_selection(widget)
        if isinstance(widget, tk.Text):
            if widget.tag_ranges("sel"):
                widget.delete("sel.first", "sel.last")
        else:
            if widget.selection_present():
                widget.delete("sel.first", "sel.last")

    def _attach_edit_menu(self, widget, *, masked_var: tk.BooleanVar | None = None):
        if isinstance(widget, tk.Text):
            widget.bind("<Control-a>", lambda _e: self._select_all(widget))
            widget.bind("<Control-A>", lambda _e: self._select_all(widget))

            def on_ctrl_v(_e):
                self._paste_into(widget)
                return "break"

            widget.bind("<<Paste>>", on_ctrl_v)

        menu = tk.Menu(widget, tearoff=0)

        def popup(e):
            widget.focus_set()
            if isinstance(widget, tk.Text):
                has_sel = bool(widget.tag_ranges("sel"))
                has_text = bool(widget.get("1.0", "end-1c"))
                if not has_sel:
                    try:
                        widget.mark_set("insert", f"@{e.x},{e.y}")
                    except tk.TclError:
                        pass
            else:
                has_sel = widget.selection_present()
                has_text = bool(widget.get())

            is_masked = masked_var is not None and not masked_var.get()
            has_clip = bool(self._clipboard_text())

            menu.delete(0, "end")
            menu.add_command(label="粘贴 (Paste)", state="normal" if has_clip else "disabled",
                             command=lambda: self._paste_into(widget))
            menu.add_command(label="复制 (Copy)", state="normal" if (has_sel and not is_masked) else "disabled",
                             command=lambda: self._copy_selection(widget))
            menu.add_command(label="剪切 (Cut)", state="normal" if (has_sel and not is_masked) else "disabled",
                             command=lambda: self._cut_selection(widget))
            menu.add_command(label="全选 (Select All)", state="normal" if has_text else "disabled",
                             command=lambda: self._select_all(widget))
            menu.add_separator()
            menu.add_command(label="清空", state="normal" if has_text else "disabled",
                             command=lambda: self._clear_widget(widget))
            try:
                menu.tk_popup(e.x_root, e.y_root)
            finally:
                menu.grab_release()
            return "break"

        widget.bind("<Button-3>", popup)

    def _attach_log_menu(self, widget: tk.Text):
        menu = tk.Menu(widget, tearoff=0)

        def popup(e):
            has_sel = bool(widget.tag_ranges("sel"))
            has_text = bool(widget.get("1.0", "end-1c").strip())
            menu.delete(0, "end")
            menu.add_command(label="复制选中", state="normal" if has_sel else "disabled",
                             command=lambda: self._copy_selection(widget))
            menu.add_command(label="复制全部日志", state="normal" if has_text else "disabled",
                             command=self._copy_all_log)
            menu.add_separator()
            menu.add_command(label="清空日志", state="normal" if has_text else "disabled",
                             command=self._clear_log)
            try:
                menu.tk_popup(e.x_root, e.y_root)
            finally:
                menu.grab_release()
            return "break"

        widget.bind("<Button-3>", popup)

    def _copy_all_log(self):
        txt = self.logbox.get("1.0", "end-1c").strip()
        if txt:
            self._copy_to_clipboard(txt)
            self._set_status("已复制全部日志到剪贴板", "ok")

    def _clear_log(self):
        self.logbox.configure(state="normal")
        self.logbox.delete("1.0", "end")
        self.logbox.configure(state="disabled")

    # ------------------------------------------------------------ Tab 0: TG 贴纸下载
    def _tab_link(self, nb):
        f = ttk.Frame(nb, style="Card.TFrame", padding=14)
        tip = tk.Label(
            f, text=BOT_HELP, justify="left", anchor="w", bg="#FFF8E6", fg="#6B4E00",
            font=("Microsoft YaHei UI", 9), padx=10, pady=6, relief="flat", wraplength=820,
        )
        tip.pack(fill="x")
        link = tk.Label(
            f, text="👉 在 Telegram 中打开 @BotFather", fg=ACCENT, bg=CARD,
            cursor="hand2", font=("Microsoft YaHei UI", 9, "underline"),
        )
        link.pack(anchor="w", pady=(4, 6))
        link.bind("<Button-1>", lambda _e: webbrowser.open("https://t.me/BotFather"))

        g = ttk.Frame(f, style="Card.TFrame")
        g.pack(fill="x")
        g.columnconfigure(1, weight=1)

        ttk.Label(g, text="Bot Token", style="Card.TLabel").grid(row=0, column=0, sticky="w", pady=3)
        self.token = tk.StringVar(value=self.cfg.get("token", ""))
        self.tok_entry = ttk.Entry(g, textvariable=self.token, show="•")
        self.tok_entry.grid(row=0, column=1, sticky="ew", padx=8)
        self.show_tok = tk.BooleanVar(value=False)
        ttk.Checkbutton(
            g, text="显示", variable=self.show_tok,
            command=lambda: self.tok_entry.configure(show="" if self.show_tok.get() else "•"),
        ).grid(row=0, column=2)
        self.remember = tk.BooleanVar(value=self.cfg.get("remember_token", True))
        ttk.Checkbutton(g, text="记住 Token", variable=self.remember).grid(row=0, column=3, padx=4)
        self._attach_edit_menu(self.tok_entry, masked_var=self.show_tok)

        ttk.Label(g, text="代理地址", style="Card.TLabel").grid(row=1, column=0, sticky="w", pady=3)
        self.proxy = tk.StringVar(value=self.cfg.get("proxy", ""))
        self.proxy_entry = ttk.Entry(g, textvariable=self.proxy)
        self.proxy_entry.grid(row=1, column=1, sticky="ew", padx=8)
        self._attach_edit_menu(self.proxy_entry)
        self.proxy_hint = tk.StringVar(value="")
        ttk.Label(g, textvariable=self.proxy_hint, style="Muted.TLabel").grid(
            row=1, column=2, columnspan=2, sticky="w",
        )

        link_lbl_box = ttk.Frame(g, style="Card.TFrame")
        link_lbl_box.grid(row=2, column=0, sticky="nw", pady=4)
        ttk.Label(link_lbl_box, text="贴纸包链接", style="Card.TLabel").pack(anchor="w")
        ttk.Button(
            link_lbl_box, text="📋 粘贴", style="Small.TButton",
            command=lambda: self._paste_into(self.links, append_line=True),
        ).pack(anchor="w", pady=(4, 2))
        ttk.Button(
            link_lbl_box, text="清空", style="Small.TButton",
            command=lambda: self._clear_widget(self.links),
        ).pack(anchor="w")

        self.links = tk.Text(g, height=5, font=("Consolas", 10), relief="solid", bd=1)
        self.links.grid(row=2, column=1, columnspan=3, sticky="ew", padx=8, pady=4)
        self._attach_edit_menu(self.links)
        ttk.Label(
            g,
            text="每行一个，支持 addstickers / addemoji 链接或包名；已升级 FFmpeg 双通道调色板编码与微信体积压制",
            style="Muted.TLabel",
        ).grid(row=3, column=1, columnspan=3, sticky="w", padx=8)

        row = ttk.Frame(f, style="Card.TFrame")
        row.pack(fill="x", pady=(12, 0))
        ttk.Button(row, text="测试 Bot 连接", command=self._test_bot).pack(side="left")
        self.keep_raw = tk.BooleanVar(value=self.cfg.get("keep_raw", False))
        ttk.Checkbutton(row, text="同时保留原始文件（独立归档至 TG贴纸原始文件）", variable=self.keep_raw).pack(side="left", padx=12)
        self.link_btn = ttk.Button(row, text="下载并转换", style="Accent.TButton", command=self._start_link)
        self.link_btn.pack(side="right")
        return f

    # ------------------------------------------------------------ Tab 1: B 站视频 / 纯音频下载
    def _tab_bilibili(self, nb):
        f = ttk.Frame(nb, style="Card.TFrame", padding=14)

        # 顶部 B 站账号状态条
        acc_bar = tk.Frame(f, bg=BILI_BG_SOFT, padx=12, pady=8, highlightthickness=1, highlightbackground="#F9C5D7")
        acc_bar.pack(fill="x", pady=(0, 10))
        self.bili_acc_var = tk.StringVar(value="游客模式（免登录最高 720P）· 扫码登录即可解锁 1080P+ / 4K")
        tk.Label(
            acc_bar, textvariable=self.bili_acc_var, bg=BILI_BG_SOFT, fg=BILI_PINK_DARK,
            font=("Microsoft YaHei UI", 9, "bold"), anchor="w",
        ).pack(side="left", fill="x", expand=True)
        self.bili_logout_btn = ttk.Button(acc_bar, text="退出登录", style="Small.TButton", command=self._bili_logout)
        self.bili_login_btn = ttk.Button(
            acc_bar, text="📷 扫码登录解锁 1080P+", style="Bili.TButton",
            command=self._open_bili_login_dialog,
        )
        self.bili_login_btn.pack(side="right")

        # 链接输入行
        in_row = ttk.Frame(f, style="Card.TFrame")
        in_row.pack(fill="x")
        ttk.Label(in_row, text="视频链接", style="Card.TLabel").pack(side="left")
        self.bili_input = tk.StringVar(value="")
        self.bili_entry = ttk.Entry(in_row, textvariable=self.bili_input)
        self.bili_entry.pack(side="left", fill="x", expand=True, padx=8)
        self._attach_edit_menu(self.bili_entry)
        ttk.Button(
            in_row, text="📋 粘贴", style="Small.TButton",
            command=lambda: self._paste_bili_and_focus(),
        ).pack(side="left", padx=(0, 4))
        ttk.Button(
            in_row, text="清空", style="Small.TButton",
            command=lambda: self.bili_input.set(""),
        ).pack(side="left", padx=(0, 8))
        self.bili_parse_btn = ttk.Button(in_row, text="解析视频", style="Bili.TButton", command=self._parse_bili_video)
        self.bili_parse_btn.pack(side="right")

        ttk.Label(
            f,
            text="支持 B 站分享文案、b23.tv 短链、网页链接、BV 号或 av 号（免登录支持 720P 视频 + 全档位纯音频）",
            style="Muted.TLabel",
        ).pack(anchor="w", pady=(3, 8))

        # 视频信息预览卡（封面 + 信息 + 模式/画质/格式选择）
        preview_box = tk.Frame(f, bg="#FCFBFE", padx=12, pady=10, highlightthickness=1, highlightbackground="#F2DCE5")
        preview_box.pack(fill="x")

        top_info = tk.Frame(preview_box, bg="#FCFBFE")
        top_info.pack(fill="x")

        # 左：16:9 封面缩略图 + 存封面按钮
        cover_col = tk.Frame(top_info, bg="#FCFBFE")
        cover_col.pack(side="left", anchor="n")
        self.bili_cover_lbl = tk.Label(
            cover_col, text="📺 解析后显示高清封面", width=28, height=7,
            bg="#F3EEF8", fg=MUTED, font=("Microsoft YaHei UI", 9), relief="flat",
        )
        self.bili_cover_lbl.pack()
        self.bili_save_cover_btn = ttk.Button(
            cover_col, text="🖼 保存高清封面", style="Small.TButton",
            command=self._save_bili_cover, state="disabled",
        )
        self.bili_save_cover_btn.pack(fill="x", pady=(6, 0))

        # 右：标题、UP 主、分P、下载模式与参数
        meta_col = tk.Frame(top_info, bg="#FCFBFE", padx=12)
        meta_col.pack(side="left", fill="both", expand=True)

        self.bili_title_var = tk.StringVar(value="尚未解析视频，请粘贴链接后点击「解析视频」")
        tk.Label(
            meta_col, textvariable=self.bili_title_var, bg="#FCFBFE", fg=TEXT_MAIN,
            font=("Microsoft YaHei UI", 11, "bold"), anchor="w", justify="left", wraplength=560,
        ).pack(fill="x")

        self.bili_meta_var = tk.StringVar(value="UP主：--  |  时长：--  |  播放：--  |  点赞：--")
        tk.Label(
            meta_col, textvariable=self.bili_meta_var, bg="#FCFBFE", fg=MUTED,
            font=("Microsoft YaHei UI", 9), anchor="w",
        ).pack(fill="x", pady=(4, 6))

        # 分 P 行（多P时启用）
        p_row = tk.Frame(meta_col, bg="#FCFBFE")
        p_row.pack(fill="x", pady=(0, 6))
        tk.Label(p_row, text="选择分P：", bg="#FCFBFE", fg=TEXT_MAIN, font=("Microsoft YaHei UI", 9)).pack(side="left")
        self.bili_page_var = tk.StringVar(value="")
        self.bili_page_cb = ttk.Combobox(p_row, textvariable=self.bili_page_var, state="disabled", width=48)
        self.bili_page_cb.pack(side="left", fill="x", expand=True)
        self.bili_page_cb.bind("<<ComboboxSelected>>", self._on_bili_page_changed)

        # 下载模式切换：视频 MP4 vs 仅下载纯音频
        mode_row = tk.Frame(meta_col, bg="#FCFBFE")
        mode_row.pack(fill="x", pady=(2, 6))
        tk.Label(mode_row, text="下载模式：", bg="#FCFBFE", fg=TEXT_MAIN, font=("Microsoft YaHei UI", 9, "bold")).pack(side="left")
        self.bili_mode = tk.StringVar(value="video")
        tk.Radiobutton(
            mode_row, text="🎬 下载视频 (MP4)", variable=self.bili_mode, value="video",
            bg="#FCFBFE", activebackground="#FCFBFE", fg=BILI_PINK_DARK,
            font=("Microsoft YaHei UI", 9, "bold"), command=self._on_bili_mode_changed,
        ).pack(side="left", padx=(6, 12))
        tk.Radiobutton(
            mode_row, text="🎵 仅下载纯音频（自动入音乐目录）", variable=self.bili_mode, value="audio",
            bg="#FCFBFE", activebackground="#FCFBFE", fg=ACCENT_DARK,
            font=("Microsoft YaHei UI", 9, "bold"), command=self._on_bili_mode_changed,
        ).pack(side="left")

        # 视频画质行
        self.bili_video_opt_row = tk.Frame(meta_col, bg="#FCFBFE")
        self.bili_video_opt_row.pack(fill="x", pady=(0, 4))
        tk.Label(self.bili_video_opt_row, text="视频画质：", bg="#FCFBFE", fg=TEXT_MAIN, font=("Microsoft YaHei UI", 9)).pack(side="left")
        self.bili_qn_var = tk.StringVar(value="")
        self.bili_qn_cb = ttk.Combobox(self.bili_video_opt_row, textvariable=self.bili_qn_var, state="readonly", width=34)
        self.bili_qn_cb.pack(side="left", padx=(4, 8))
        self.bili_locked_var = tk.StringVar(value="")
        tk.Label(
            self.bili_video_opt_row, textvariable=self.bili_locked_var, bg="#FCFBFE", fg=BILI_PINK_DARK,
            font=("Microsoft YaHei UI", 8), anchor="w",
        ).pack(side="left", fill="x", expand=True)

        # 纯音频选项行（默认隐藏，切换纯音频模式时显示）
        self.bili_audio_opt_row = tk.Frame(meta_col, bg="#FCFBFE")
        tk.Label(self.bili_audio_opt_row, text="音轨音质：", bg="#FCFBFE", fg=TEXT_MAIN, font=("Microsoft YaHei UI", 9)).pack(side="left")
        self.bili_audio_var = tk.StringVar(value="")
        self.bili_audio_cb = ttk.Combobox(self.bili_audio_opt_row, textvariable=self.bili_audio_var, state="readonly", width=18)
        self.bili_audio_cb.pack(side="left", padx=(4, 10))
        tk.Label(self.bili_audio_opt_row, text="导出格式：", bg="#FCFBFE", fg=TEXT_MAIN, font=("Microsoft YaHei UI", 9)).pack(side="left")
        self.bili_audio_fmt_var = tk.StringVar(value=bili.AUDIO_FORMATS[0][1])
        self.bili_audio_fmt_cb = ttk.Combobox(
            self.bili_audio_opt_row, textvariable=self.bili_audio_fmt_var, state="readonly", width=26,
            values=[lbl for _, lbl in bili.AUDIO_FORMATS],
        )
        self.bili_audio_fmt_cb.pack(side="left", padx=(4, 0))

        # 底部操作条：分类保存路径预览 + 联动转 GIF + 开始下载
        act_row = ttk.Frame(f, style="Card.TFrame")
        act_row.pack(fill="x", pady=(10, 0))
        self.bili_dest_hint = tk.StringVar(value="")
        ttk.Label(act_row, textvariable=self.bili_dest_hint, style="Muted.TLabel").pack(side="left", fill="x", expand=True)
        self.bili_to_gif_btn = ttk.Button(
            act_row, text="🎞 发送到本地转 GIF", style="Small.TButton",
            command=self._send_last_bili_to_local, state="disabled",
        )
        self.bili_to_gif_btn.pack(side="right", padx=(0, 8))
        self.bili_dl_btn = ttk.Button(
            act_row, text="开始下载", style="Bili.TButton",
            command=self._start_bili_download, state="disabled",
        )
        self.bili_dl_btn.pack(side="right")

        return f

    # ------------------------------------------------------------ Tab 2: 本地文件转换
    def _tab_local(self, nb):
        f = ttk.Frame(nb, style="Card.TFrame", padding=14)
        drop = tk.Label(
            f,
            text="⬇  把贴纸文件、视频文件或整个文件夹拖到这里\n\n支持 .webp  .webm  .tgs  .mp4  →  无损 PNG / 透明 GIF",
            bg="#F0EEFC", fg=ACCENT, font=("Microsoft YaHei UI", 12, "bold"),
            relief="ridge", bd=2, height=7, cursor="hand2",
        )
        drop.pack(fill="x")
        drop.bind("<Button-1>", lambda _e: self._add_files())
        if HAS_DND:
            drop.drop_target_register(DND_FILES)
            drop.dnd_bind("<<Drop>>", self._on_drop)
            drop.dnd_bind("<<DropEnter>>", lambda e: drop.configure(bg="#E2DEFA") or e.action)
            drop.dnd_bind("<<DropLeave>>", lambda e: drop.configure(bg="#F0EEFC") or e.action)
        self.drop = drop

        row = ttk.Frame(f, style="Card.TFrame")
        row.pack(fill="x", pady=(12, 0))
        ttk.Button(row, text="添加文件", command=self._add_files).pack(side="left")
        ttk.Button(row, text="添加文件夹", command=self._add_dir).pack(side="left", padx=6)
        ttk.Button(row, text="清空列表", command=self._clear).pack(side="left")
        self.count = tk.StringVar(value="未添加文件")
        ttk.Label(row, textvariable=self.count, style="Muted.TLabel").pack(side="left", padx=12)
        self.local_btn = ttk.Button(row, text="开始转换", style="Accent.TButton", command=self._start_local)
        self.local_btn.pack(side="right")
        return f

    # ------------------------------------------------------------ Tab 3: 分类路径与参数设置
    def _tab_settings(self, nb):
        f = ttk.Frame(nb, style="Card.TFrame", padding=12)

        # 1. 五大分类保存路径
        path_box = ttk.LabelFrame(f, text=" 下载保存位置分类（可分别自定义目录或恢复默认） ", padding=(10, 6))
        path_box.pack(fill="x", pady=(0, 8))
        path_box.columnconfigure(1, weight=1)

        self.out = tk.StringVar(value=self.cfg.get("out", str(DEFAULT_TG_IMG_DIR)))
        self.raw_out = tk.StringVar(value=self.cfg.get("raw_out", str(DEFAULT_TG_RAW_DIR)))
        self.bili_video_out = tk.StringVar(value=self.cfg.get("bili_video_out", str(DEFAULT_BILI_VIDEO_DIR)))
        self.bili_audio_out = tk.StringVar(value=self.cfg.get("bili_audio_out", str(DEFAULT_BILI_AUDIO_DIR)))
        self.bili_cover_out = tk.StringVar(value=self.cfg.get("bili_cover_out", str(DEFAULT_BILI_COVER_DIR)))

        rows = [
            ("TG 转换图片", self.out, DEFAULT_TG_IMG_DIR),
            ("TG 原始贴纸", self.raw_out, DEFAULT_TG_RAW_DIR),
            ("B 站视频 (MP4)", self.bili_video_out, DEFAULT_BILI_VIDEO_DIR),
            ("B 站纯音频", self.bili_audio_out, DEFAULT_BILI_AUDIO_DIR),
            ("B 站高清封面", self.bili_cover_out, DEFAULT_BILI_COVER_DIR),
        ]
        for idx, (label, var, default_p) in enumerate(rows):
            ttk.Label(path_box, text=label, style="Card.TLabel").grid(row=idx, column=0, sticky="w", pady=2)
            ent = ttk.Entry(path_box, textvariable=var)
            ent.grid(row=idx, column=1, sticky="ew", padx=6, pady=2)
            self._attach_edit_menu(ent)
            ttk.Button(
                path_box, text="浏览", style="Small.TButton",
                command=lambda v=var, t=label: self._pick_dir_into(v, f"选择{t}保存文件夹"),
            ).grid(row=idx, column=2, padx=(0, 3))
            ttk.Button(
                path_box, text="打开", style="Small.TButton",
                command=lambda v=var, d=default_p: self._open_dir(v.get().strip() or str(d)),
            ).grid(row=idx, column=3, padx=(0, 3))
            ttk.Button(
                path_box, text="默认", style="Small.TButton",
                command=lambda v=var, d=default_p: self._reset_dir(v, d),
            ).grid(row=idx, column=4)

        # 2. 动图输出参数 + 微信体积自动压制
        gif_box = ttk.LabelFrame(f, text=" 动图输出参数与微信体积压制 ", padding=(10, 8))
        gif_box.pack(fill="x")

        row1 = ttk.Frame(gif_box, style="Card.TFrame")
        row1.pack(fill="x")
        ttk.Label(row1, text="动图尺寸", style="Card.TLabel").pack(side="left")
        self.size = tk.StringVar(value=self.cfg.get("size", "300"))
        ttk.Combobox(
            row1, textvariable=self.size, width=7, state="readonly",
            values=["160", "240", "300", "360", "512", "原尺寸"],
        ).pack(side="left", padx=(4, 14))

        ttk.Label(row1, text="帧率", style="Card.TLabel").pack(side="left")
        self.fps = tk.StringVar(value=self.cfg.get("fps", "15"))
        ttk.Combobox(
            row1, textvariable=self.fps, width=6, state="readonly",
            values=["10", "12", "15", "20", "25", "30", "原帧率"],
        ).pack(side="left", padx=(4, 14))

        ttk.Label(row1, text="微信体积压制", style="Card.TLabel").pack(side="left")
        saved_cap = int(self.cfg.get("max_gif_size_kb", 0) or 0)
        self.gif_cap = tk.StringVar(value=WECHAT_KB_TO_LABEL.get(saved_cap, WECHAT_CAP_OPTIONS[0][0]))
        ttk.Combobox(
            row1, textvariable=self.gif_cap, width=18, state="readonly",
            values=[lbl for lbl, _ in WECHAT_CAP_OPTIONS],
        ).pack(side="left", padx=(4, 14))

        self.white = tk.BooleanVar(value=self.cfg.get("white_bg", False))
        ttk.Checkbutton(row1, text="填充白色背景", variable=self.white).pack(side="left")

        ttk.Label(
            gif_box,
            text="静态图片恒输出无损 PNG；动态 WebP / TGS / WebM / MP4 统一采用 FFmpeg palettegen+paletteuse 高质量编码，开启微信压制后超限自动二次瘦身。",
            style="Muted.TLabel",
        ).pack(anchor="w", pady=(6, 0))

        self._update_bili_dest_hint()
        return f

    def _pick_dir_into(self, var: tk.StringVar, title: str):
        d = filedialog.askdirectory(title=title, initialdir=var.get())
        if d:
            var.set(d)
            self._update_bili_dest_hint()
            self._persist()

    def _reset_dir(self, var: tk.StringVar, default_p: Path):
        var.set(str(default_p))
        self._update_bili_dest_hint()
        self._persist()

    def _open_dir(self, path_str: str):
        p = Path(path_str)
        p.mkdir(parents=True, exist_ok=True)
        os.startfile(p)

    def _open_active_out(self):
        tab = self.nb.index("current")
        if tab == 1:
            if self.bili_mode.get() == "audio":
                self._open_dir(self.bili_audio_out.get().strip() or str(DEFAULT_BILI_AUDIO_DIR))
            else:
                self._open_dir(self.bili_video_out.get().strip() or str(DEFAULT_BILI_VIDEO_DIR))
        else:
            self._open_dir(self.out.get().strip() or str(DEFAULT_TG_IMG_DIR))

    def _update_bili_dest_hint(self):
        if not hasattr(self, "bili_dest_hint"):
            return
        if self.bili_mode.get() == "audio":
            p = self.bili_audio_out.get().strip() or str(DEFAULT_BILI_AUDIO_DIR)
            self.bili_dest_hint.set(f"🎵 音频保存目录：{p}")
        else:
            p = self.bili_video_out.get().strip() or str(DEFAULT_BILI_VIDEO_DIR)
            self.bili_dest_hint.set(f"🎬 视频保存目录：{p}")

    def _refresh_proxy_hint(self):
        sys_p = detect_proxy()
        if sys_p:
            self.proxy_hint.set(f"留空用系统代理（已检测：{sys_p}）")
        else:
            self.proxy_hint.set("留空用系统代理（如 127.0.0.1:7890）")

    # ------------------------------------------------------------ B 站账号 & 扫码登录弹窗
    def _refresh_bili_account_ui(self):
        acc = self.bili_account
        if acc:
            tip = "已解锁 1080P60 / 4K" if acc.get("is_vip") else "已解锁 1080P 高清"
            self.bili_acc_var.set(f"✔ 已登录：{acc.get('uname')}（{acc.get('vip_label')} · {tip}）")
            self.bili_login_btn.configure(text="切换账号")
            if not self.bili_logout_btn.winfo_ismapped():
                self.bili_logout_btn.pack(side="right", padx=(6, 0))
        else:
            self.bili_acc_var.set("游客模式（免登录最高 720P）· 扫码登录即可解锁 1080P+ / 4K")
            self.bili_login_btn.configure(text="📷 扫码登录解锁 1080P+")
            if self.bili_logout_btn.winfo_ismapped():
                self.bili_logout_btn.pack_forget()

    def _verify_bili_account_bg(self, silent: bool = True):
        try:
            acc = bili.fetch_account_info(self.bili_cookie)
            self.q.put(("bili_account", (acc, silent)))
        except Exception as e:  # noqa: BLE001
            if not silent:
                self.q.put(("log", f"⚠ 校验 B 站账号失败：{core.redact_secrets(str(e))}"))

    def _apply_bili_cookie(self, raw_cookie: str):
        norm = bili.normalize_auth_cookie(raw_cookie)
        if not norm:
            return
        self.bili_cookie = norm
        self._persist()
        self.log("🔐 正在校验 B 站登录状态…")
        threading.Thread(target=self._verify_bili_account_bg, args=(False,), daemon=True).start()

    def _bili_logout(self):
        self.bili_cookie = ""
        self.bili_account = None
        self._persist()
        self._refresh_bili_account_ui()
        self.log("👋 已退出 B 站账号，已切回免登录 720P 模式")
        if self.bili_video:
            self._refresh_bili_page_streams(self.bili_video["selected_cid"])

    def _open_bili_login_dialog(self):
        win = tk.Toplevel(self.root)
        win.title(f"{APP_NAME} - 扫码登录 B 站")
        win.geometry("430x530")
        win.resizable(False, False)
        win.configure(bg=CARD)
        win.transient(self.root)
        win.grab_set()
        try:
            win.iconbitmap(str(resource("icon.ico")))
        except Exception:  # noqa: BLE001
            pass

        closed = {"flag": False}
        state = {"qrcode_key": None, "photo": None}

        top = tk.Frame(win, bg=BILI_BG_SOFT, padx=16, pady=12)
        top.pack(fill="x")
        tk.Label(top, text="📷 手机 B 站扫码登录", bg=BILI_BG_SOFT, fg=BILI_PINK_DARK,
                 font=("Microsoft YaHei UI", 13, "bold")).pack(anchor="w")
        tk.Label(top, text="直连 B 站官方接口，凭证仅保存于本机配置，随时可退出",
                 bg=BILI_BG_SOFT, fg=MUTED, font=("Microsoft YaHei UI", 9)).pack(anchor="w", pady=(2, 0))

        body = tk.Frame(win, bg=CARD, padx=20, pady=14)
        body.pack(fill="both", expand=True)

        qr_lbl = tk.Label(body, text="正在生成官方二维码…", width=28, height=13,
                          bg="#FAF8FC", fg=MUTED, relief="solid", bd=1)
        qr_lbl.pack()

        status_var = tk.StringVar(value="正在请求 B 站登录二维码…")
        tk.Label(body, textvariable=status_var, bg=CARD, fg=TEXT_MAIN,
                 font=("Microsoft YaHei UI", 9, "bold"), wraplength=380, justify="center").pack(pady=(10, 8))

        btn_row = tk.Frame(body, bg=CARD)
        btn_row.pack()

        def load_qr():
            state["qrcode_key"] = None
            status_var.set("正在生成新的登录二维码…")

            def worker():
                try:
                    sess = bili.create_qr_login()
                    state["qrcode_key"] = sess["qrcode_key"]
                    if HAS_QR:
                        qr = qrcode.QRCode(box_size=6, border=2)
                        qr.add_data(sess["url"])
                        qr.make(fit=True)
                        img = qr.make_image(fill_color="black", back_color="white").convert("RGB").resize((220, 220))
                        win.after(0, lambda im=img: show_qr_img(im))
                    else:
                        win.after(0, lambda: status_var.set("缺少 qrcode 模块，请使用下方手动粘贴 Cookie"))
                except Exception as e:  # noqa: BLE001
                    win.after(0, lambda err=str(e): status_var.set(f"获取二维码失败：{err}"))

            threading.Thread(target=worker, daemon=True).start()

        def show_qr_img(im: Image.Image):
            if closed["flag"]:
                return
            photo = ImageTk.PhotoImage(im)
            state["photo"] = photo
            qr_lbl.configure(image=photo, text="", width=220, height=220)
            status_var.set("请打开手机 B 站 App → 扫一扫上方二维码确认登录")

        def poll_loop():
            if closed["flag"]:
                return
            key = state.get("qrcode_key")
            if key:
                def check():
                    try:
                        res = bili.poll_qr_login(key)
                    except Exception:  # noqa: BLE001
                        return
                    if closed["flag"]:
                        return
                    st = res["status"]
                    win.after(0, lambda m=res["message"]: status_var.set(m))
                    if st == "SUCCESS" and res.get("cookie"):
                        ck = res["cookie"]
                        win.after(0, lambda: on_success(ck))
                    elif st == "EXPIRED":
                        state["qrcode_key"] = None

                threading.Thread(target=check, daemon=True).start()
            win.after(2000, poll_loop)

        def on_success(ck: str):
            if closed["flag"]:
                return
            closed["flag"] = True
            win.destroy()
            self._apply_bili_cookie(ck)

        ttk.Button(btn_row, text="刷新二维码", command=load_qr).pack(side="left", padx=4)
        ttk.Button(btn_row, text="关闭", command=lambda: close_win()).pack(side="left", padx=4)

        # 高级：手动粘贴 Cookie 兜底
        sep = ttk.Separator(body, orient="horizontal")
        sep.pack(fill="x", pady=(14, 8))
        adv_row = tk.Frame(body, bg=CARD)
        adv_row.pack(fill="x")
        ttk.Label(adv_row, text="手动 SESSDATA：", style="Muted.TLabel").pack(side="left")
        ck_var = tk.StringVar(value="")
        ck_ent = ttk.Entry(adv_row, textvariable=ck_var, show="•")
        ck_ent.pack(side="left", fill="x", expand=True, padx=4)
        self._attach_edit_menu(ck_ent)
        ttk.Button(
            adv_row, text="使用", style="Small.TButton",
            command=lambda: on_success(ck_var.get().strip()) if ck_var.get().strip() else None,
        ).pack(side="right")

        def close_win():
            closed["flag"] = True
            win.destroy()

        win.protocol("WM_DELETE_WINDOW", close_win)
        load_qr()
        win.after(2000, poll_loop)

    # ------------------------------------------------------------ B 站视频解析与下载
    def _paste_bili_and_focus(self):
        clip = self._clipboard_text().strip()
        if clip:
            self.bili_input.set(clip.replace("\r", " ").replace("\n", " "))
        else:
            self._set_status("剪贴板为空")

    def _on_bili_mode_changed(self):
        if self.bili_mode.get() == "audio":
            self.bili_video_opt_row.pack_forget()
            self.bili_audio_opt_row.pack(fill="x", pady=(0, 4))
            self.bili_dl_btn.configure(text="下载纯音频", style="Accent.TButton")
        else:
            self.bili_audio_opt_row.pack_forget()
            self.bili_video_opt_row.pack(fill="x", pady=(0, 4))
            self.bili_dl_btn.configure(text="开始下载视频", style="Bili.TButton")
        self._update_bili_dest_hint()

    def _parse_bili_video(self):
        raw = self.bili_input.get().strip()
        if not raw:
            messagebox.showinfo(APP_NAME, "请先粘贴 B 站视频链接、分享文案或 BV 号")
            return
        cookie = self.bili_cookie

        def job():
            self.log(f"📺 正在解析 B 站视频：{bili.extract_preview_label(raw) or raw[:40]}")
            info = bili.fetch_video_info(raw, cookie)
            cover_bytes = None
            if info.get("cover_url"):
                try:
                    cover_bytes = bili.fetch_bytes(info["cover_url"])
                except Exception:  # noqa: BLE001
                    cover_bytes = None
            self.q.put(("bili_parsed", (info, cover_bytes)))
            self.log(
                f"✔ 解析成功「{info['title']}」UP主：{info['owner_name']}（"
                f"{len(info['qualities'])} 档画质 / {len(info['audio_options'])} 档纯音频）"
            )
            self.q.put(("status_ok", f"B 站视频解析完成：{info['bvid']}"))

        self._run(job)

    def _on_bili_page_changed(self, _event=None):
        if not self.bili_video:
            return
        idx = self.bili_page_cb.current()
        pages = self.bili_video.get("pages") or []
        if 0 <= idx < len(pages):
            cid = pages[idx]["cid"]
            if cid != self.bili_video["selected_cid"]:
                self._refresh_bili_page_streams(cid)

    def _refresh_bili_page_streams(self, cid: int):
        video = self.bili_video
        if not video:
            return
        cookie = self.bili_cookie

        def job():
            self.log(f"📑 正在获取分P画质与音轨（cid={cid}）…")
            bundle = bili.fetch_streams_for_cid(video["bvid"], cid, cookie)
            page = next((p for p in video["pages"] if p["cid"] == cid), video["pages"][0])
            updated = dict(video)
            updated["selected_cid"] = cid
            updated["duration"] = page["duration"]
            updated["qualities"] = bundle["qualities"]
            updated["audio_options"] = bundle["audio_options"]
            updated["locked_high_qualities"] = bundle["locked_high_qualities"]
            self.q.put(("bili_parsed", (updated, None)))
            self.q.put(("status_ok", f"已切换至 P{page['page']}：{page['part_title']}"))

        self._run(job)

    def _apply_bili_parsed_ui(self, info: dict, cover_bytes: bytes | None):
        self.bili_video = info
        self.bili_title_var.set(f"{info['title']}  [{info['bvid']}]")
        self.bili_meta_var.set(
            f"UP主：{info['owner_name']}  |  时长：{bili.format_duration(info['duration'])}  |  "
            f"播放：{bili.format_count(info['view'])}  |  点赞：{bili.format_count(info['like'])}"
        )
        pages = info.get("pages") or []
        page_labels = [f"P{p['page']} · {p['part_title']} ({bili.format_duration(p['duration'])})" for p in pages]
        self.bili_page_cb.configure(values=page_labels, state="readonly" if len(pages) > 1 else "disabled")
        sel_p = next((i for i, p in enumerate(pages) if p["cid"] == info["selected_cid"]), 0)
        if page_labels:
            self.bili_page_cb.current(sel_p)

        q_labels = [
            f"{q['label']} · {q['codec_label']}" if q.get("codec_label") else q["label"]
            for q in info.get("qualities") or []
        ]
        self.bili_qn_cb.configure(values=q_labels)
        if q_labels:
            self.bili_qn_cb.current(0)

        a_labels = [a["label"] for a in info.get("audio_options") or []]
        self.bili_audio_cb.configure(values=a_labels)
        if a_labels:
            self.bili_audio_cb.current(0)

        locked = info.get("locked_high_qualities") or []
        if locked and not self.bili_account:
            self.bili_locked_var.set(f"🔒 登录解锁：{' / '.join(locked[:3])}")
        else:
            self.bili_locked_var.set("")

        if cover_bytes:
            try:
                im = Image.open(io.BytesIO(cover_bytes)).convert("RGB")
                im.thumbnail((224, 126), Image.LANCZOS)
                photo = ImageTk.PhotoImage(im)
                self.bili_cover_photo = photo
                self.bili_cover_lbl.configure(image=photo, text="", width=im.width, height=im.height)
            except Exception:  # noqa: BLE001
                pass

        self.bili_save_cover_btn.configure(state="normal" if info.get("cover_url") else "disabled")
        self.bili_dl_btn.configure(state="normal")
        self._on_bili_mode_changed()

    def _save_bili_cover(self):
        video = self.bili_video
        if not video or not video.get("cover_url"):
            return
        cover_dir = Path(self.bili_cover_out.get().strip() or DEFAULT_BILI_COVER_DIR)

        def job():
            cover_dir.mkdir(parents=True, exist_ok=True)
            url = video["cover_url"]
            ext = url.split("?", 1)[0].rsplit(".", 1)[-1].lower()
            if ext not in ("jpg", "jpeg", "png", "webp"):
                ext = "jpg"
            dst = core.unique_path(cover_dir / f"{core.safe_name(video['title'])}_封面.{ext}")
            data = bili.fetch_bytes(url)
            dst.write_bytes(data)
            self.log(f"🖼 高清封面已保存：{dst}")
            self.q.put(("status_ok", f"封面已保存：{dst.name}"))
            self.q.put(("info", f"高清封面已保存！\n\n位置：\n{dst}"))

        self._run(job)

    def _start_bili_download(self):
        video = self.bili_video
        if not video:
            messagebox.showinfo(APP_NAME, "请先解析一个 B 站视频")
            return
        if not self.ffmpeg:
            messagebox.showwarning(APP_NAME, "未找到 ffmpeg，无法进行音视频混流或音频导出")
            return

        mode = self.bili_mode.get()
        cookie = self.bili_cookie
        pages = video.get("pages") or []
        active_page = next((p for p in pages if p["cid"] == video["selected_cid"]), pages[0] if pages else None)
        p_suffix = f"_P{active_page['page']}" if (len(pages) > 1 and active_page) else ""
        display_title = (
            f"{video['title']} [P{active_page['page']} {active_page['part_title']}]"
            if (len(pages) > 1 and active_page) else video["title"]
        )

        if mode == "audio":
            a_list = video.get("audio_options") or []
            if not a_list:
                messagebox.showwarning(APP_NAME, "该视频暂未提供独立音频轨")
                return
            a_idx = max(0, self.bili_audio_cb.current())
            chosen_audio = a_list[min(a_idx, len(a_list) - 1)]
            fmt_idx = max(0, self.bili_audio_fmt_cb.current())
            fmt_ext, fmt_label = bili.AUDIO_FORMATS[min(fmt_idx, len(bili.AUDIO_FORMATS) - 1)]
            out_dir = Path(self.bili_audio_out.get().strip() or DEFAULT_BILI_AUDIO_DIR)

            def job():
                out_dir.mkdir(parents=True, exist_ok=True)
                tmp_dir = Path(tempfile.mkdtemp(prefix="bili_aud_"))
                try:
                    self.log(f"▶ 开始下载 B 站纯音频「{display_title}」（{chosen_audio['label']} · {fmt_label}）")
                    raw_aud = tmp_dir / "audio.m4s"

                    def on_p(done, total):
                        pct = int(done * 100 / total) if total > 0 else 40
                        self.q.put(("bili_prog", (int(pct * 0.88), 100, f"下载音频 {core.format_size(done)} / {core.format_size(max(total, done))} ({pct}%)")))

                    bili.download_stream(
                        chosen_audio["audio_url"], chosen_audio.get("backups") or [],
                        raw_aud, cookie, on_progress=on_p, stop=lambda: self.cancel,
                    )
                    self.q.put(("bili_prog", (92, 100, f"正在导出 {fmt_ext.upper()} 并写入歌名/UP主元数据…")))
                    base = core.safe_name(f"{video['title']}{p_suffix}_{video['owner_name']}")
                    final_dst = core.unique_path(out_dir / f"{base}.{fmt_ext}")
                    bili.export_audio_file(
                        self.ffmpeg, raw_aud, final_dst, fmt_ext,
                        title=display_title, artist=video["owner_name"],
                        source_is_flac=bool(chosen_audio.get("is_flac")),
                    )
                    self.q.put(("bili_prog", (100, 100, f"纯音频已保存：{final_dst.name}")))
                    self.log(f"🎉 纯音频下载完成：{final_dst} ({core.format_size(final_dst.stat().st_size)})")
                    self.q.put(("bili_done", (final_dst, False)))
                    self.q.put(("status_ok", f"纯音频已保存：{final_dst.name}"))
                    self.q.put(("info", f"纯音频下载完成！\n\n保存路径：\n{final_dst}"))
                finally:
                    shutil.rmtree(tmp_dir, ignore_errors=True)

            self._run(job)
        else:
            q_list = video.get("qualities") or []
            if not q_list:
                messagebox.showwarning(APP_NAME, "没有可用的视频画质流")
                return
            q_idx = max(0, self.bili_qn_cb.current())
            chosen_q = q_list[min(q_idx, len(q_list) - 1)]
            out_dir = Path(self.bili_video_out.get().strip() or DEFAULT_BILI_VIDEO_DIR)

            def job():
                out_dir.mkdir(parents=True, exist_ok=True)
                tmp_dir = Path(tempfile.mkdtemp(prefix="bili_vid_"))
                try:
                    self.log(f"▶ 开始下载 B 站视频「{display_title}」（{chosen_q['label']}）")
                    qn_tag = chosen_q["label"].split(" ", 1)[0].split("（", 1)[0]
                    base = core.safe_name(f"{video['title']}{p_suffix}_{qn_tag}")
                    final_dst = core.unique_path(out_dir / f"{base}.mp4")

                    if chosen_q["mode"] == "MP4_DIRECT":
                        def on_p(done, total):
                            pct = int(done * 100 / total) if total > 0 else 40
                            self.q.put(("bili_prog", (pct, 100, f"下载视频 {core.format_size(done)} / {core.format_size(max(total, done))} ({pct}%)")))

                        tmp_mp4 = tmp_dir / "direct.mp4"
                        bili.download_stream(
                            chosen_q["video_url"], chosen_q.get("video_backups") or [],
                            tmp_mp4, cookie, on_progress=on_p, stop=lambda: self.cancel,
                        )
                        shutil.move(str(tmp_mp4), str(final_dst))
                    else:
                        v_file = tmp_dir / "video.m4s"
                        a_file = tmp_dir / "audio.m4s"

                        def on_vp(done, total):
                            pct = int(done * 100 / total) if total > 0 else 30
                            self.q.put(("bili_prog", (int(pct * 0.74), 100, f"下载视频轨 {core.format_size(done)} / {core.format_size(max(total, done))} ({pct}%)")))

                        bili.download_stream(
                            chosen_q["video_url"], chosen_q.get("video_backups") or [],
                            v_file, cookie, on_progress=on_vp, stop=lambda: self.cancel,
                        )
                        if chosen_q.get("audio_url"):
                            def on_ap(done, total):
                                pct = int(done * 100 / total) if total > 0 else 50
                                self.q.put(("bili_prog", (74 + int(pct * 0.18), 100, f"下载音频轨 {core.format_size(done)} / {core.format_size(max(total, done))} ({pct}%)")))

                            bili.download_stream(
                                chosen_q["audio_url"], chosen_q.get("audio_backups") or [],
                                a_file, cookie, on_progress=on_ap, stop=lambda: self.cancel,
                            )
                            self.q.put(("bili_prog", (95, 100, "正在无损封装音视频为 MP4…")))
                            bili.mux_dash_to_mp4(self.ffmpeg, v_file, a_file, final_dst)
                        else:
                            shutil.move(str(v_file), str(final_dst))

                    self.q.put(("bili_prog", (100, 100, f"视频已保存：{final_dst.name}")))
                    self.log(f"🎉 视频下载完成：{final_dst} ({core.format_size(final_dst.stat().st_size)})")
                    self.q.put(("bili_done", (final_dst, True)))
                    self.q.put(("status_ok", f"视频已保存：{final_dst.name}"))
                    self.q.put(("info", f"B 站视频下载完成！\n\n保存路径：\n{final_dst}\n\n提示：可点「发送到本地转 GIF」直接制作动图表情包！"))
                finally:
                    shutil.rmtree(tmp_dir, ignore_errors=True)

            self._run(job)

    def _send_last_bili_to_local(self):
        if not self.bili_last_file or not self.bili_last_file.exists() or not self.bili_last_is_video:
            messagebox.showinfo(APP_NAME, "请先下载一个 B 站 MP4 视频")
            return
        self._add_paths([self.bili_last_file])
        self.nb.select(2)
        self._set_status(f"已将「{self.bili_last_file.name}」发送到本地转换页，可直接转成 GIF！", "ok")

    # ------------------------------------------------------------ 报错弹窗
    def _show_error_dialog(self, title: str, summary: str, details: str):
        safe_sum = core.redact_secrets(summary)
        safe_det = core.redact_secrets(details)
        win = tk.Toplevel(self.root)
        win.title(f"{APP_NAME} - {title}")
        win.geometry("620x380")
        win.minsize(480, 280)
        win.configure(bg=BG)
        win.transient(self.root)
        win.grab_set()
        try:
            win.iconbitmap(str(resource("icon.ico")))
        except Exception:  # noqa: BLE001
            pass

        top = ttk.Frame(win, padding=(16, 14, 16, 8))
        top.pack(fill="x")
        ttk.Label(top, text=f"❌ {safe_sum}", style="StatusErr.TLabel",
                  wraplength=580, justify="left").pack(anchor="w")

        mid = ttk.Frame(win, padding=(16, 0, 16, 8))
        mid.pack(fill="both", expand=True)
        txt = tk.Text(mid, bg="#1A1A2B", fg="#FFB4B4", font=("Consolas", 9),
                      relief="flat", padx=10, pady=8, wrap="word")
        sb = ttk.Scrollbar(mid, orient="vertical", command=txt.yview)
        txt.configure(yscrollcommand=sb.set)
        sb.pack(side="right", fill="y")
        txt.pack(side="left", fill="both", expand=True)
        txt.insert("1.0", safe_det)
        txt.configure(state="disabled")
        self._attach_log_menu(txt)

        btns = ttk.Frame(win, padding=(16, 0, 16, 14))
        btns.pack(fill="x")

        def copy_err():
            self._copy_to_clipboard(f"{safe_sum}\n\n{safe_det}")
            copy_btn.configure(text="✔ 已复制报错")

        copy_btn = ttk.Button(btns, text="复制报错详情", command=copy_err)
        copy_btn.pack(side="left")
        ttk.Button(btns, text="关闭", style="Accent.TButton", command=win.destroy).pack(side="right")
        win.bind("<Escape>", lambda _e: win.destroy())
        win.focus_set()

    # ------------------------------------------------------------ 本地文件
    def _on_drop(self, e):
        self.drop.configure(bg="#F0EEFC")
        self._add_paths(self.root.tk.splitlist(e.data))
        return e.action

    def _add_files(self):
        fs = filedialog.askopenfilenames(
            title="选择贴纸或视频文件",
            filetypes=[("贴纸/视频文件", "*.webp *.webm *.tgs *.mp4"), ("所有文件", "*.*")],
        )
        if fs:
            self._add_paths(fs)

    def _add_dir(self):
        d = filedialog.askdirectory(title="选择包含贴纸的文件夹")
        if d:
            self._add_paths([d])

    def _add_paths(self, paths):
        new = core.collect_files(paths)
        known = {str(p.resolve()).lower() for p in self.files}
        added = [p for p in new if str(p.resolve()).lower() not in known]
        self.files += added
        self._update_count()
        if added:
            self.log(f"➕ 添加了 {len(added)} 个文件（共 {len(self.files)} 个）")
        else:
            self.log("没有找到可转换的新文件（支持 .webp / .webm / .tgs / .mp4）")

    def _clear(self):
        self.files.clear()
        self._update_count()

    def _update_count(self):
        if not self.files:
            self.count.set("未添加文件")
            return
        kinds: dict[str, int] = {}
        for p in self.files:
            kinds[p.suffix.lower()] = kinds.get(p.suffix.lower(), 0) + 1
        self.count.set(f"已添加 {len(self.files)} 个：" + "，".join(f"{k} ×{v}" for k, v in sorted(kinds.items())))

    # ------------------------------------------------------------ 公共控制
    def _opts(self) -> core.Options:
        s, f = self.size.get(), self.fps.get()
        cap_kb = WECHAT_LABEL_TO_KB.get(self.gif_cap.get(), 0)
        return core.Options(
            size=int(s) if s.isdigit() else 0,
            fps=int(f) if f.isdigit() else 0,
            white_bg=self.white.get(),
            max_gif_size_kb=cap_kb,
        )

    def _out_dir(self) -> Path | None:
        p = Path(self.out.get().strip() or DEFAULT_TG_IMG_DIR)
        try:
            p.mkdir(parents=True, exist_ok=True)
        except Exception as e:  # noqa: BLE001
            self._show_error_dialog("目录错误", f"无法创建输出文件夹：{p}", str(e))
            return None
        return p

    def _persist(self):
        self.cfg.update(
            out=self.out.get(),
            raw_out=self.raw_out.get(),
            bili_video_out=self.bili_video_out.get(),
            bili_audio_out=self.bili_audio_out.get(),
            bili_cover_out=self.bili_cover_out.get(),
            size=self.size.get(),
            fps=self.fps.get(),
            white_bg=self.white.get(),
            max_gif_size_kb=WECHAT_LABEL_TO_KB.get(self.gif_cap.get(), 0),
            proxy=self.proxy.get().strip(),
            keep_raw=self.keep_raw.get(),
            remember_token=self.remember.get(),
            token=self.token.get().strip() if self.remember.get() else "",
            bili_cookie=self.bili_cookie,
            bili_account=self.bili_account,
        )
        save_cfg(self.cfg)

    def _set_status(self, text: str, level: str = "normal"):
        self.status.set(core.redact_secrets(text))
        style = {"err": "StatusErr.TLabel", "ok": "StatusOk.TLabel"}.get(level, "Status.TLabel")
        self.status_lbl.configure(style=style)

    def _busy(self, on: bool):
        st = "disabled" if on else "normal"
        self.local_btn.configure(state=st)
        self.link_btn.configure(state=st)
        self.bili_parse_btn.configure(state=st)
        if on:
            self.bili_dl_btn.configure(state="disabled")
        elif self.bili_video:
            self.bili_dl_btn.configure(state="normal")
        self.cancel_btn.configure(state="normal" if on else "disabled")

    def _run(self, target):
        if self.worker and self.worker.is_alive():
            messagebox.showinfo(APP_NAME, "当前已有任务正在执行，请等待完成或先点击「取消任务」")
            return
        self._persist()
        self.cancel = False
        self._busy(True)
        self._set_status("正在处理…")
        self.pb.configure(value=0, maximum=1)
        self.worker = threading.Thread(target=self._wrap, args=(target,), daemon=True)
        self.worker.start()

    def _wrap(self, target):
        try:
            target()
        except Exception as e:  # noqa: BLE001
            if self.cancel:
                self.q.put(("log", "⏹ 任务已取消"))
                self.q.put(("status", "已取消"))
            else:
                safe_e = core.redact_secrets(str(e))
                tb = core.redact_secrets(traceback.format_exc())
                self.q.put(("log", f"❌ 出错：{safe_e}"))
                self.q.put(("status_err", f"出错：{safe_e[:80]}"))
                self.q.put(("err_dlg", ("任务出错", safe_e, tb)))
        finally:
            self.q.put(("done", None))

    def _do_cancel(self):
        self.cancel = True
        self._set_status("正在取消…")

    def log(self, msg: str):
        self.q.put(("log", core.redact_secrets(msg)))

    def _log_tag(self, msg: str) -> str:
        s = msg.lstrip()
        if s.startswith("❌") or " ❌ " in msg:
            return "err"
        if s.startswith(("⚠", "⏹")):
            return "warn"
        if s.startswith(("✔", "🎉")):
            return "ok"
        return ""

    def _poll(self):
        try:
            while True:
                kind, val = self.q.get_nowait()
                if kind == "log":
                    self.logbox.configure(state="normal")
                    self.logbox.insert("end", f"{time.strftime('%H:%M:%S')}  ", "dim")
                    tag = self._log_tag(val)
                    if tag:
                        self.logbox.insert("end", f"{val}\n", tag)
                    else:
                        self.logbox.insert("end", f"{val}\n")
                    self.logbox.see("end")
                    self.logbox.configure(state="disabled")
                elif kind == "progress":
                    i, n = val
                    self.pb.configure(maximum=max(n, 1), value=i)
                    self._set_status(f"处理中 {i}/{n}")
                elif kind == "bili_prog":
                    cur, mx, label = val
                    self.pb.configure(maximum=max(mx, 1), value=cur)
                    self._set_status(label)
                elif kind == "bili_parsed":
                    info, cover_bytes = val
                    self._apply_bili_parsed_ui(info, cover_bytes)
                elif kind == "bili_done":
                    fpath, is_vid = val
                    self.bili_last_file = fpath
                    self.bili_last_is_video = is_vid
                    self.bili_to_gif_btn.configure(state="normal" if is_vid else "disabled")
                elif kind == "bili_account":
                    acc, silent = val
                    self.bili_account = acc
                    self._persist()
                    self._refresh_bili_account_ui()
                    if acc:
                        tip = "已解锁 1080P60 / 4K" if acc.get("is_vip") else "已解锁 1080P"
                        if not silent:
                            self.log(f"🎉 B 站登录成功：{acc.get('uname')}（{acc.get('vip_label')}，{tip}）")
                            self._set_status(f"已登录 B 站：{acc.get('uname')}（{tip}）", "ok")
                            if self.bili_video:
                                self._refresh_bili_page_streams(self.bili_video["selected_cid"])
                    elif not silent:
                        self.log("⚠ B 站登录凭证无效或已过期，请重新扫码登录")
                        self._set_status("登录凭证无效或已过期", "err")
                elif kind == "status":
                    self._set_status(val, "normal")
                elif kind == "status_ok":
                    self._set_status(val, "ok")
                elif kind == "status_err":
                    self._set_status(val, "err")
                elif kind == "done":
                    self._busy(False)
                elif kind == "info":
                    messagebox.showinfo(APP_NAME, val)
                elif kind == "err_dlg":
                    title, summary, details = val
                    self._show_error_dialog(title, summary, details)
        except queue.Empty:
            pass
        self.root.after(80, self._poll)

    # ------------------------------------------------------------ 本地 & TG 任务
    def _start_local(self):
        if not self.files:
            messagebox.showinfo(APP_NAME, "请先拖入或添加要转换的贴纸/视频文件")
            return
        out = self._out_dir()
        if not out:
            return
        files, opt = list(self.files), self._opts()
        dst = out / f"本地转换_{time.strftime('%Y%m%d_%H%M%S')}"

        def job():
            self.log(f"▶ 开始转换 {len(files)} 个文件 → {dst}")
            ok = fail = 0
            errors: list[str] = []
            for i, f in enumerate(files, 1):
                if self.cancel:
                    self.log("⏹ 已取消")
                    break
                try:
                    r = core.convert_file(f, dst, opt, self.ffmpeg)
                    ok += 1
                    self.log(f"  ✔ {f.name} → {r.name}  ({core.format_size(r.stat().st_size)})")
                except Exception as e:  # noqa: BLE001
                    fail += 1
                    errors.append(f"{f.name}：{e}")
                    self.log(f"  ❌ {f.name}：{e}")
                self.q.put(("progress", (i, len(files))))
            self.log(f"🎉 完成：成功 {ok}，失败 {fail}。输出：{dst}")
            if ok and not fail:
                self.q.put(("status_ok", f"转换完成：成功 {ok} 个"))
                self.q.put(("info", f"转换完成！成功 {ok} 个。\n\n输出文件夹：\n{dst}"))
            elif ok and fail:
                self.q.put(("status_err", f"部分失败：成功 {ok}，失败 {fail}"))
                preview = "\n".join(errors[:10])
                if len(errors) > 10:
                    preview += f"\n…另有 {len(errors) - 10} 条报错，请查看主界面日志"
                self.q.put(("info", f"转换完成：成功 {ok} 个，失败 {fail} 个。\n\n输出文件夹：\n{dst}\n\n失败详情：\n{preview}"))
            elif fail:
                self.q.put(("status_err", f"转换失败（{fail} 个文件出错）"))
                self.q.put(("err_dlg", ("本地转换失败", f"共 {fail} 个文件转换失败", "\n".join(errors))))

        self._run(job)

    def _client(self) -> core.TelegramClient | None:
        self._refresh_proxy_hint()
        tok = self.token.get().strip()
        if not tok or ":" not in tok:
            messagebox.showwarning(
                APP_NAME, "请先填写 Telegram Bot Token。\n\n获取方法：在 Telegram 里找 @BotFather，"
                          "发送 /newbot 创建 Bot，然后把它回复的 Token 粘贴到这里。",
            )
            return None
        try:
            return core.TelegramClient(tok, self.proxy.get())
        except Exception as e:  # noqa: BLE001
            self.log(f"❌ 代理配置错误：{e}")
            self._set_status(f"代理配置错误：{e}", "err")
            self._show_error_dialog("代理配置错误", "无法初始化网络代理", str(e))
            return None

    def _test_bot(self):
        c = self._client()
        if not c:
            return

        def job():
            self.log(f"🔌 正在测试 Bot 连接…（网络模式：{c.proxy_desc()}）")
            try:
                me = c.get_me()
                self.log(f"✔ 连接成功：@{me.get('username')}")
                self.q.put(("status_ok", f"Bot 连接正常：@{me.get('username')}"))
                self.q.put(("info", f"连接成功！\nBot：@{me.get('username')}\n网络模式：{c.proxy_desc()}"))
            except Exception as e:  # noqa: BLE001
                safe_e = core.redact_secrets(str(e))
                self.log(f"❌ 连接失败：{safe_e}")
                self.q.put(("status_err", f"连接失败：{safe_e.splitlines()[0][:80]}"))
                details = (
                    f"网络模式：{c.proxy_desc()}\n\n报错信息：\n{safe_e}\n\n"
                    "排查建议：\n"
                    "1. 确认代理软件已开启，且节点可以访问 api.telegram.org\n"
                    "2. 如系统代理未生效，可在「代理地址」手动填写 HTTP 端口（如 127.0.0.1:7890）\n"
                    "3. 如提示 Unauthorized / Not Found，请检查 Bot Token 是否完整复制"
                )
                self.q.put(("err_dlg", ("Bot 连接失败", "无法连接到 Telegram Bot API", details)))

        self._run(job)

    def _start_link(self):
        raw = [ln for ln in self.links.get("1.0", "end").splitlines() if ln.strip()]
        names, bad = [], []
        for ln in raw:
            n = core.parse_pack_name(ln)
            (names if n else bad).append(n or ln)
        if bad:
            messagebox.showwarning(APP_NAME, "无法识别这些链接：\n" + "\n".join(bad))
            return
        if not names:
            messagebox.showinfo(APP_NAME, "请粘贴贴纸包链接（支持右键粘贴），例如：\nhttps://t.me/addstickers/xxxx")
            return
        c = self._client()
        if not c:
            return
        out = self._out_dir()
        if not out:
            return
        opt = self._opts()
        keep = self.keep_raw.get()
        raw_root = Path(self.raw_out.get().strip() or DEFAULT_TG_RAW_DIR)

        def job():
            self.log(f"🌐 网络模式：{c.proxy_desc()}")
            total_ok = total_fail = 0
            errors: list[str] = []
            last = None
            for n in names:
                if self.cancel:
                    break
                self.log(f"🔍 获取贴纸包：{n}")
                try:
                    last, ok, fail = core.download_pack(
                        c, n, out, opt, self.ffmpeg, self.log,
                        lambda i, t: self.q.put(("progress", (i, t))),
                        stop=lambda: self.cancel, keep_raw=keep, raw_root=raw_root, errors=errors,
                    )
                    total_ok += ok
                    total_fail += fail
                    self.log(f"🎉 {n}：成功 {ok}，失败 {fail}")
                except Exception as e:  # noqa: BLE001
                    total_fail += 1
                    safe_e = core.redact_secrets(str(e))
                    errors.append(f"贴纸包 {n}：{safe_e}")
                    self.log(f"❌ {n}：{safe_e}")

            if total_ok and not total_fail:
                self.q.put(("status_ok", f"下载转换完成：成功 {total_ok} 张"))
                where = last if len(names) == 1 else out
                self.q.put(("info", f"下载转换完成！成功 {total_ok} 张。\n\n输出文件夹：\n{where}"))
            elif total_ok and total_fail:
                self.q.put(("status_err", f"部分失败：成功 {total_ok} 张，失败 {total_fail} 张"))
                where = last if len(names) == 1 else out
                preview = "\n".join(errors[:15])
                if len(errors) > 15:
                    preview += f"\n…另有 {len(errors) - 15} 条报错，请查看主界面日志"
                self.q.put(("info", f"下载转换完成：成功 {total_ok} 张，失败 {total_fail} 张。\n\n输出文件夹：\n{where}\n\n部分失败原因：\n{preview}"))
            elif total_fail:
                first_err = errors[0] if errors else "未知错误"
                self.q.put(("status_err", f"下载失败：{first_err[:70]}"))
                detail_lines = [f"网络模式：{c.proxy_desc()}", "", "具体报错："]
                detail_lines.extend(errors[:25])
                if len(errors) > 25:
                    detail_lines.append(f"…另有 {len(errors) - 25} 条报错，请查看主界面日志")
                self.q.put(("err_dlg", ("下载失败", f"贴纸包下载失败（共 {total_fail} 项出错）", "\n".join(detail_lines))))
            else:
                self.q.put(("status", "已取消"))

        self._run(job)

    def _on_close(self):
        self._persist()
        self.cancel = True
        self.root.destroy()

    def run(self):
        self.root.mainloop()


def selftest(out_dir: str, files: list[str]):
    """打包后自检：exe --selftest <输出目录> [--bili=BV...] [文件...]"""
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    proxies, source = core.get_system_proxies()
    lines = [
        f"version={VERSION}",
        f"ffmpeg={core.find_ffmpeg()}",
        f"dnd={HAS_DND}",
        f"qr={HAS_QR}",
        f"proxy_source={source}",
        f"proxies={proxies}",
    ]
    for f in files:
        if f.startswith("--bili="):
            bvid = f[len("--bili="):]
            try:
                info = bili.fetch_video_info(bvid)
                lines.append(
                    f"BILI_OK bvid={info['bvid']} title={info['title'][:30]} "
                    f"q={len(info['qualities'])} a={len(info['audio_options'])}"
                )
            except Exception as e:  # noqa: BLE001
                lines.append(f"BILI_FAIL {e!r}")
            continue
        if f.startswith("--net="):
            tok_file = Path(f[len("--net="):])
            try:
                tok = tok_file.read_text(encoding="utf-8").strip()
                cli = core.TelegramClient(tok, "")
                me = cli.get_me()
                lines.append(f"NET_OK proxy={cli.proxy_desc()} bot=@{me.get('username')}")
            except Exception as e:  # noqa: BLE001
                lines.append(f"NET_FAIL {e!r}")
            continue
        try:
            r = core.convert_file(Path(f), out, core.Options(max_gif_size_kb=500), core.find_ffmpeg())
            lines.append(f"OK {Path(f).name} -> {r.name} {r.stat().st_size}")
        except Exception as e:  # noqa: BLE001
            lines.append(f"FAIL {Path(f).name}: {e!r}")
    (out / "selftest.txt").write_text("\n".join(lines), encoding="utf-8")


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "--selftest":
        selftest(sys.argv[2], sys.argv[3:])
        sys.exit(0)
    if os.name == "nt":
        try:
            import ctypes
            ctypes.windll.shcore.SetProcessDpiAwareness(1)
        except Exception:  # noqa: BLE001
            pass
    App().run()
