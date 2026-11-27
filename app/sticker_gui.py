"""TG 贴纸转换器 —— 图形界面"""
from __future__ import annotations

import json
import os
import queue
import sys
import threading
import time
import tkinter as tk
import traceback
import webbrowser
from pathlib import Path
from tkinter import filedialog, messagebox, ttk

import sticker_core as core

try:
    from tkinterdnd2 import DND_FILES, TkinterDnD
    HAS_DND = True
except Exception:  # noqa: BLE001
    HAS_DND = False

APP_NAME = "TG 贴纸转换器"
VERSION = "1.1"
CFG_DIR = Path(os.environ.get("APPDATA", Path.home())) / "TGStickerConverter"
CFG_FILE = CFG_DIR / "config.json"
DEFAULT_OUT = Path.home() / "Pictures" / "TG贴纸转换"

ACCENT = "#6C5CE7"
BG = "#F5F4FB"
CARD = "#FFFFFF"
MUTED = "#6B6B80"
ERR_FG = "#C92A2A"
OK_FG = "#2B8A3E"

BOT_HELP = (
    "通过链接下载需免费创建一个 Telegram Bot（仅读取公开贴纸包，不接触账号）：\n"
    "  1. 打开 @BotFather 发送 /newbot，按提示起名（用户名须以 bot 结尾）\n"
    "  2. 把返回的 Token（如 123456789:AAH...）粘贴到下方（请勿外传，泄露可发 /revoke 重置）\n"
    "中国大陆网络需开启代理：留空将自动读取 Windows 系统代理，也可手动填写 HTTP 代理端口。"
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
        self.root.geometry("850x780")
        self.root.minsize(740, 680)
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

        self._style()
        self._build()
        self._refresh_proxy_hint()
        self._poll()
        self.log(f"✨ {APP_NAME} v{VERSION} 已就绪。支持 .webp / .webm / .tgs / .mp4 → PNG / GIF")
        sys_p = detect_proxy()
        if sys_p:
            self.log(f"🌐 已检测到系统代理：{sys_p}")
        if not self.ffmpeg:
            self.log("⚠ 未找到 ffmpeg，视频贴纸（.webm/.mp4）将无法转换")
        if not HAS_DND:
            self.log("⚠ 拖放组件加载失败，请使用「添加文件」按钮")
        self.root.protocol("WM_DELETE_WINDOW", self._on_close)

    # ------------------------------------------------------------ UI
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
        st.configure("TLabel", background=BG)
        st.configure("Card.TLabel", background=CARD)
        st.configure("Muted.TLabel", background=CARD, foreground=MUTED)
        st.configure("SubMuted.TLabel", background=BG, foreground=MUTED, font=("Microsoft YaHei UI", 9))
        st.configure("Title.TLabel", background=BG, font=("Microsoft YaHei UI", 16, "bold"),
                     foreground="#2D2A4A")
        st.configure("Sub.TLabel", background=BG, foreground=MUTED)
        st.configure("Status.TLabel", background=BG, foreground="#2D2A4A")
        st.configure("StatusErr.TLabel", background=BG, foreground=ERR_FG,
                     font=("Microsoft YaHei UI", 10, "bold"))
        st.configure("StatusOk.TLabel", background=BG, foreground=OK_FG,
                     font=("Microsoft YaHei UI", 10, "bold"))
        st.configure("TCheckbutton", background=CARD)
        st.configure("TNotebook", background=BG, borderwidth=0)
        st.configure("TNotebook.Tab", padding=(16, 6), font=("Microsoft YaHei UI", 10, "bold"))
        st.map("TNotebook.Tab", background=[("selected", CARD)], foreground=[("selected", ACCENT)])
        st.configure("Accent.TButton", background=ACCENT, foreground="white",
                     font=("Microsoft YaHei UI", 10, "bold"), padding=(14, 6), borderwidth=0)
        st.map("Accent.TButton", background=[("active", "#5A4BD6"), ("disabled", "#B9B3EE")])
        st.configure("TButton", padding=(10, 5))
        st.configure("Small.TButton", padding=(6, 2), font=("Microsoft YaHei UI", 9))
        st.configure("Horizontal.TProgressbar", background=ACCENT, troughcolor="#E4E1F5",
                     borderwidth=0, thickness=10)
        st.configure("TLabelframe", background=CARD)
        st.configure("TLabelframe.Label", background=CARD, foreground="#2D2A4A",
                     font=("Microsoft YaHei UI", 10, "bold"))

    def _build(self):
        r = self.root
        head = ttk.Frame(r, padding=(18, 12, 18, 4))
        head.pack(fill="x")
        ttk.Label(head, text="🐾 TG 贴纸转换器", style="Title.TLabel").pack(anchor="w")
        ttk.Label(head, text="把 Telegram 的 webp / webm / tgs 贴纸转成 QQ、微信能直接用的 PNG / GIF",
                  style="Sub.TLabel").pack(anchor="w")

        nb = ttk.Notebook(r)
        nb.pack(fill="both", expand=False, padx=18, pady=(6, 6))
        self.nb = nb
        nb.add(self._tab_local(nb), text="  📁 本地文件转换  ")
        nb.add(self._tab_link(nb), text="  🔗 贴纸包链接下载  ")
        nb.bind("<<NotebookTabChanged>>", lambda _e: self._refresh_proxy_hint())

        self._settings(r)

        bottom = ttk.Frame(r, padding=(18, 0, 18, 12))
        bottom.pack(fill="both", expand=True)

        bar = ttk.Frame(bottom)
        bar.pack(fill="x", pady=(0, 6))
        self.status = tk.StringVar(value="就绪")
        self.status_lbl = ttk.Label(bar, textvariable=self.status, style="Status.TLabel")
        self.status_lbl.pack(side="left", fill="x", expand=True)
        self.cancel_btn = ttk.Button(bar, text="取消", command=self._do_cancel, state="disabled")
        self.cancel_btn.pack(side="right")
        ttk.Button(bar, text="打开输出文件夹", command=self._open_out).pack(side="right", padx=6)

        self.pb = ttk.Progressbar(bottom, mode="determinate")
        self.pb.pack(fill="x", pady=(0, 6))

        log_bar = ttk.Frame(bottom)
        log_bar.pack(fill="x", pady=(0, 3))
        ttk.Label(log_bar, text="运行日志 / 报错详情（右键可复制）", style="SubMuted.TLabel").pack(side="left")
        ttk.Button(log_bar, text="清空日志", style="Small.TButton",
                   command=self._clear_log).pack(side="right")
        ttk.Button(log_bar, text="复制日志", style="Small.TButton",
                   command=self._copy_all_log).pack(side="right", padx=(0, 6))

        log_wrap = ttk.Frame(bottom)
        log_wrap.pack(fill="both", expand=True)
        self.logbox = tk.Text(log_wrap, height=9, bg="#1E1E2E", fg="#E0DEF4", relief="flat",
                              font=("Consolas", 9), padx=8, pady=6, wrap="word",
                              insertbackground="white")
        sb = ttk.Scrollbar(log_wrap, orient="vertical", command=self.logbox.yview)
        self.logbox.configure(yscrollcommand=sb.set)
        sb.pack(side="right", fill="y")
        self.logbox.pack(side="left", fill="both", expand=True)
        self.logbox.tag_configure("dim", foreground="#9B99B8")
        self.logbox.tag_configure("err", foreground="#FF6B6B", font=("Consolas", 9, "bold"))
        self.logbox.tag_configure("warn", foreground="#FFD166")
        self.logbox.tag_configure("ok", foreground="#7EE787")
        self.logbox.configure(state="disabled")
        self._attach_log_menu(self.logbox)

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
            clean = text.replace("\r", "").replace("\n", "").strip()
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
        """为 Entry / Text 添加标准 Windows 右键菜单（支持右键粘贴/复制/剪切/全选/清空）"""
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
            menu.add_command(
                label="粘贴 (Paste)",
                state="normal" if has_clip else "disabled",
                command=lambda: self._paste_into(widget),
            )
            menu.add_command(
                label="复制 (Copy)",
                state="normal" if (has_sel and not is_masked) else "disabled",
                command=lambda: self._copy_selection(widget),
            )
            menu.add_command(
                label="剪切 (Cut)",
                state="normal" if (has_sel and not is_masked) else "disabled",
                command=lambda: self._cut_selection(widget),
            )
            menu.add_command(
                label="全选 (Select All)",
                state="normal" if has_text else "disabled",
                command=lambda: self._select_all(widget),
            )
            menu.add_separator()
            menu.add_command(
                label="清空",
                state="normal" if has_text else "disabled",
                command=lambda: self._clear_widget(widget),
            )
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
            menu.add_command(
                label="复制选中",
                state="normal" if has_sel else "disabled",
                command=lambda: self._copy_selection(widget),
            )
            menu.add_command(
                label="复制全部日志",
                state="normal" if has_text else "disabled",
                command=self._copy_all_log,
            )
            menu.add_separator()
            menu.add_command(
                label="清空日志",
                state="normal" if has_text else "disabled",
                command=self._clear_log,
            )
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

    # ------------------------------------------------------------ 标签页
    def _tab_local(self, nb):
        f = ttk.Frame(nb, style="Card.TFrame", padding=14)
        drop = tk.Label(
            f, text="⬇  把贴纸文件或文件夹拖到这里\n\n支持 .webp  .webm  .tgs  .mp4",
            bg="#F0EEFC", fg=ACCENT, font=("Microsoft YaHei UI", 12, "bold"),
            relief="ridge", bd=2, height=5, cursor="hand2")
        drop.pack(fill="x")
        drop.bind("<Button-1>", lambda e: self._add_files())
        if HAS_DND:
            drop.drop_target_register(DND_FILES)
            drop.dnd_bind("<<Drop>>", self._on_drop)
            drop.dnd_bind("<<DropEnter>>", lambda e: drop.configure(bg="#E2DEFA") or e.action)
            drop.dnd_bind("<<DropLeave>>", lambda e: drop.configure(bg="#F0EEFC") or e.action)
        self.drop = drop

        row = ttk.Frame(f, style="Card.TFrame")
        row.pack(fill="x", pady=(10, 0))
        ttk.Button(row, text="添加文件", command=self._add_files).pack(side="left")
        ttk.Button(row, text="添加文件夹", command=self._add_dir).pack(side="left", padx=6)
        ttk.Button(row, text="清空列表", command=self._clear).pack(side="left")
        self.count = tk.StringVar(value="未添加文件")
        ttk.Label(row, textvariable=self.count, style="Muted.TLabel").pack(side="left", padx=12)
        self.local_btn = ttk.Button(row, text="开始转换", style="Accent.TButton",
                                    command=self._start_local)
        self.local_btn.pack(side="right")
        return f

    def _tab_link(self, nb):
        f = ttk.Frame(nb, style="Card.TFrame", padding=14)
        tip = tk.Label(f, text=BOT_HELP, justify="left", anchor="w", bg="#FFF8E6", fg="#6B4E00",
                       font=("Microsoft YaHei UI", 9), padx=10, pady=6, relief="flat",
                       wraplength=760)
        tip.pack(fill="x")
        link = tk.Label(f, text="👉 在 Telegram 中打开 @BotFather", fg=ACCENT, bg=CARD,
                        cursor="hand2", font=("Microsoft YaHei UI", 9, "underline"))
        link.pack(anchor="w", pady=(4, 6))
        link.bind("<Button-1>", lambda e: webbrowser.open("https://t.me/BotFather"))

        g = ttk.Frame(f, style="Card.TFrame")
        g.pack(fill="x")
        g.columnconfigure(1, weight=1)

        ttk.Label(g, text="Bot Token", style="Card.TLabel").grid(row=0, column=0, sticky="w", pady=3)
        self.token = tk.StringVar(value=self.cfg.get("token", ""))
        self.tok_entry = ttk.Entry(g, textvariable=self.token, show="•")
        self.tok_entry.grid(row=0, column=1, sticky="ew", padx=8)
        self.show_tok = tk.BooleanVar(value=False)
        ttk.Checkbutton(g, text="显示", variable=self.show_tok,
                        command=lambda: self.tok_entry.configure(
                            show="" if self.show_tok.get() else "•")).grid(row=0, column=2)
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
            row=1, column=2, columnspan=2, sticky="w")

        link_lbl_box = ttk.Frame(g, style="Card.TFrame")
        link_lbl_box.grid(row=2, column=0, sticky="nw", pady=3)
        ttk.Label(link_lbl_box, text="贴纸包链接", style="Card.TLabel").pack(anchor="w")
        ttk.Button(link_lbl_box, text="📋 粘贴", style="Small.TButton",
                   command=lambda: self._paste_into(self.links, append_line=True)).pack(anchor="w", pady=(4, 2))
        ttk.Button(link_lbl_box, text="清空", style="Small.TButton",
                   command=lambda: self._clear_widget(self.links)).pack(anchor="w")

        self.links = tk.Text(g, height=4, font=("Consolas", 10), relief="solid", bd=1)
        self.links.grid(row=2, column=1, columnspan=3, sticky="ew", padx=8, pady=3)
        self._attach_edit_menu(self.links)
        ttk.Label(g, text="每行一个，支持右键粘贴或点左侧「粘贴」，如 https://t.me/addstickers/xxxx（也支持 addemoji）",
                  style="Muted.TLabel").grid(row=3, column=1, columnspan=3, sticky="w", padx=8)

        row = ttk.Frame(f, style="Card.TFrame")
        row.pack(fill="x", pady=(8, 0))
        ttk.Button(row, text="测试 Bot 连接", command=self._test_bot).pack(side="left")
        self.keep_raw = tk.BooleanVar(value=self.cfg.get("keep_raw", False))
        ttk.Checkbutton(row, text="同时保留原始文件", variable=self.keep_raw).pack(side="left", padx=10)
        self.link_btn = ttk.Button(row, text="下载并转换", style="Accent.TButton",
                                   command=self._start_link)
        self.link_btn.pack(side="right")
        return f

    def _refresh_proxy_hint(self):
        sys_p = detect_proxy()
        if sys_p:
            self.proxy_hint.set(f"留空用系统代理（已检测：{sys_p}）")
        else:
            self.proxy_hint.set("留空用系统代理（未检测到，如 127.0.0.1:7890）")

    def _settings(self, r):
        box = ttk.LabelFrame(r, text=" 输出设置 ", padding=(12, 6))
        box.pack(fill="x", padx=18, pady=(0, 6))
        box.columnconfigure(1, weight=1)
        ttk.Label(box, text="输出文件夹", style="Card.TLabel").grid(row=0, column=0, sticky="w")
        self.out = tk.StringVar(value=self.cfg.get("out", str(DEFAULT_OUT)))
        self.out_entry = ttk.Entry(box, textvariable=self.out)
        self.out_entry.grid(row=0, column=1, sticky="ew", padx=8)
        self._attach_edit_menu(self.out_entry)
        ttk.Button(box, text="浏览…", command=self._pick_out).grid(row=0, column=2)

        row = ttk.Frame(box, style="Card.TFrame")
        row.grid(row=1, column=0, columnspan=3, sticky="w", pady=(6, 0))
        ttk.Label(row, text="动图尺寸", style="Card.TLabel").pack(side="left")
        self.size = tk.StringVar(value=self.cfg.get("size", "300"))
        ttk.Combobox(row, textvariable=self.size, width=7, state="readonly",
                     values=["160", "240", "300", "360", "512", "原尺寸"]).pack(side="left", padx=(4, 14))
        ttk.Label(row, text="帧率", style="Card.TLabel").pack(side="left")
        self.fps = tk.StringVar(value=self.cfg.get("fps", "15"))
        ttk.Combobox(row, textvariable=self.fps, width=6, state="readonly",
                     values=["10", "12", "15", "20", "25", "30", "原帧率"]).pack(side="left", padx=(4, 14))
        self.white = tk.BooleanVar(value=self.cfg.get("white_bg", False))
        ttk.Checkbutton(row, text="白色背景（解决深色模式下的白边/锯齿）",
                        variable=self.white).pack(side="left")
        ttk.Label(box, text="静态图片输出为无损 PNG，尺寸保持原样；动图输出为 GIF。推荐动图 300px / 15fps，兼顾清晰和文件大小。",
                  style="Muted.TLabel").grid(row=2, column=0, columnspan=3, sticky="w", pady=(4, 0))

    # ------------------------------------------------------------ 报错弹窗
    def _show_error_dialog(self, title: str, summary: str, details: str):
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
        ttk.Label(top, text=f"❌ {summary}", style="StatusErr.TLabel",
                  wraplength=580, justify="left").pack(anchor="w")

        mid = ttk.Frame(win, padding=(16, 0, 16, 8))
        mid.pack(fill="both", expand=True)
        txt = tk.Text(mid, bg="#1E1E2E", fg="#FFB4B4", font=("Consolas", 9),
                      relief="flat", padx=10, pady=8, wrap="word")
        sb = ttk.Scrollbar(mid, orient="vertical", command=txt.yview)
        txt.configure(yscrollcommand=sb.set)
        sb.pack(side="right", fill="y")
        txt.pack(side="left", fill="both", expand=True)
        txt.insert("1.0", details)
        txt.configure(state="disabled")
        self._attach_log_menu(txt)

        btns = ttk.Frame(win, padding=(16, 0, 16, 14))
        btns.pack(fill="x")

        def copy_err():
            self._copy_to_clipboard(f"{summary}\n\n{details}")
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
            title="选择贴纸文件",
            filetypes=[("贴纸文件", "*.webp *.webm *.tgs *.mp4"), ("所有文件", "*.*")])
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
        kinds = {}
        for p in self.files:
            kinds[p.suffix.lower()] = kinds.get(p.suffix.lower(), 0) + 1
        self.count.set(f"已添加 {len(self.files)} 个：" +
                       "，".join(f"{k} ×{v}" for k, v in sorted(kinds.items())))

    # ------------------------------------------------------------ 公共
    def _opts(self) -> core.Options:
        s, f = self.size.get(), self.fps.get()
        return core.Options(size=int(s) if s.isdigit() else 0,
                            fps=int(f) if f.isdigit() else 0,
                            white_bg=self.white.get())

    def _out_dir(self) -> Path | None:
        p = Path(self.out.get().strip() or DEFAULT_OUT)
        try:
            p.mkdir(parents=True, exist_ok=True)
        except Exception as e:  # noqa: BLE001
            self._show_error_dialog("目录错误", f"无法创建输出文件夹：{p}", str(e))
            return None
        return p

    def _pick_out(self):
        d = filedialog.askdirectory(title="选择输出文件夹", initialdir=self.out.get())
        if d:
            self.out.set(d)

    def _open_out(self):
        p = Path(self.out.get().strip() or DEFAULT_OUT)
        p.mkdir(parents=True, exist_ok=True)
        os.startfile(p)

    def _persist(self):
        self.cfg.update(out=self.out.get(), size=self.size.get(), fps=self.fps.get(),
                        white_bg=self.white.get(), proxy=self.proxy.get().strip(),
                        keep_raw=self.keep_raw.get(), remember_token=self.remember.get(),
                        token=self.token.get().strip() if self.remember.get() else "")
        save_cfg(self.cfg)

    def _set_status(self, text: str, level: str = "normal"):
        self.status.set(text)
        style = {"err": "StatusErr.TLabel", "ok": "StatusOk.TLabel"}.get(level, "Status.TLabel")
        self.status_lbl.configure(style=style)

    def _busy(self, on: bool):
        st = "disabled" if on else "normal"
        self.local_btn.configure(state=st)
        self.link_btn.configure(state=st)
        self.cancel_btn.configure(state="normal" if on else "disabled")

    def _run(self, target):
        if self.worker and self.worker.is_alive():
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
            tb = traceback.format_exc()
            self.q.put(("log", f"❌ 未预期异常：{e}"))
            self.q.put(("status_err", f"出错：{e}"))
            self.q.put(("err_dlg", ("运行出错", str(e), tb)))
        finally:
            self.q.put(("done", None))

    def _do_cancel(self):
        self.cancel = True
        self._set_status("正在取消…")

    def log(self, msg: str):
        self.q.put(("log", msg))

    def _log_tag(self, msg: str) -> str:
        s = msg.lstrip()
        if s.startswith("❌") or " ❌ " in msg:
            return "err"
        if s.startswith("⚠"):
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

    # ------------------------------------------------------------ 任务
    def _start_local(self):
        if not self.files:
            messagebox.showinfo(APP_NAME, "请先拖入或添加要转换的贴纸文件")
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
                    self.log(f"  ✔ {f.name} → {r.name}  ({r.stat().st_size / 1024:.0f} KB)")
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
                          "发送 /newbot 创建 Bot，然后把它回复的 Token 粘贴到这里。")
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
                self.log(f"❌ 连接失败：{e}")
                self.q.put(("status_err", f"连接失败：{str(e).splitlines()[0][:80]}"))
                details = (
                    f"网络模式：{c.proxy_desc()}\n\n"
                    f"报错信息：\n{e}\n\n"
                    "排查建议：\n"
                    "1. 确认代理软件已开启，且节点可以访问 api.telegram.org\n"
                    "2. 如系统代理未生效，可在「代理地址」手动填写 HTTP 端口（如 127.0.0.1:7890 或 127.0.0.1:7990）\n"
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
        opt, keep = self._opts(), self.keep_raw.get()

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
                        stop=lambda: self.cancel, keep_raw=keep, errors=errors)
                    total_ok += ok
                    total_fail += fail
                    self.log(f"🎉 {n}：成功 {ok}，失败 {fail}")
                except Exception as e:  # noqa: BLE001
                    total_fail += 1
                    errors.append(f"贴纸包 {n}：{e}")
                    self.log(f"❌ {n}：{e}")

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
                self.q.put(("err_dlg", ("下载失败", f"贴纸包下载失败（共 {total_fail} 项出错）",
                                        "\n".join(detail_lines))))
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
    """打包后自检：sticker.exe --selftest <输出目录> <文件...>，结果写入 selftest.txt"""
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    proxies, source = core.get_system_proxies()
    lines = [
        f"version={VERSION}",
        f"ffmpeg={core.find_ffmpeg()}",
        f"dnd={HAS_DND}",
        f"proxy_source={source}",
        f"proxies={proxies}",
    ]
    for f in files:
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
            r = core.convert_file(Path(f), out, core.Options(), core.find_ffmpeg())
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
