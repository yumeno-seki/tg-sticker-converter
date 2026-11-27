# 🐾 TG 贴纸转换器（TG Sticker Converter）

将 Telegram 的静态、动态与视频贴纸（`.webp` / `.webm` / `.tgs` / `.mp4`）本地转换为 QQ、微信可直接使用的无损 PNG 与透明 GIF。

支持 **Android 手机端** 与 **Windows 桌面端**，纯本地离线转换、免费开源、无广告。

## 格式支持

| 原始格式 | 输出格式 | 特性 |
| --- | --- | --- |
| 静态 `.webp` | 无损 `.png` | 保留原分辨率与透明背景 |
| 动态 `.webp` | 透明 `.gif` | 逐帧保留原帧率与透明背景 |
| 矢量 `.tgs` | 透明 `.gif` | Lottie 矢量渲染 + 调色板优化 |
| 视频 `.webm` / `.mp4` | 透明 `.gif` | `libvpx-vp9` 解码保留透明通道 |

同时支持 `addstickers` 贴纸包与 `addemoji` 自定义小表情包链接。

## 主要功能

### Android 手机版（v1.1）
- 切回 App 自动识别剪贴板里的贴纸包链接，也支持系统分享唤起
- 解析后先预览 3 列缩略图网格，自由勾选/全选/反选后再保存
- 默认归档到系统相册 `Pictures/TG贴纸转换/<贴纸包名>/`，结果区支持单击分享与多选批量分享到 QQ/微信
- 支持下载时同时保存原始文件（默认 `Download/TG贴纸原始文件/<贴纸包名>/`）
- 本地转换支持多选文件或直接选择整个文件夹递归导入
- 设置页可自定义图片与原始文件保存路径，调节动图尺寸、帧率与白色背景填充
- 兼容 Android 8.0 ~ Android 15（16KB 页对齐）

### Windows 桌面版（v1.1）
- 单文件免安装，内置 `ffmpeg` 与 `rlottie`，双击即用
- 支持拖放文件或文件夹批量转换
- 支持多行贴纸包链接、输入框右键菜单（粘贴/复制/剪切/全选/清空）与一键粘贴
- 自动合并 Windows 系统代理与环境变量代理，弹窗清晰展示报错详情

## 下载与使用

1. 前往本仓库右侧 **Releases** 页面下载：
   - 安卓手机：`TG贴纸转换器.apk`
   - Windows 电脑：`TG贴纸转换器.exe`
2. 如需通过链接下载贴纸包，可在 Telegram 找 `@BotFather` 发送 `/newbot` 免费创建一个 Bot，把得到的 Token 填入软件设置中即可（Bot 仅读取公开贴纸包，请妥善保管 Token，泄露可发送 `/revoke` 重置）。

## 从源码构建

### Windows 桌面版（`app/`）
需要 Python 3.10+ 与 `ffmpeg`：
```powershell
pip install pillow rlottie-python tkinterdnd2 pyinstaller
powershell -ExecutionPolicy Bypass -File app\build.ps1
```

### Android 手机版（`android/`）
需要 JDK 17、Android SDK 35 与 Gradle 8.11+：
```bash
cd android
gradle assembleRelease
```

## 目录说明

- `app/`：Windows 图形界面源码与打包脚本
- `android/`：Android Kotlin + Jetpack Compose 工程
- `tg_sticker_convert.py`：命令行脚本版

## 开源协议

本项目基于 GPL-3.0 协议开源（详见 `LICENSE`）。
