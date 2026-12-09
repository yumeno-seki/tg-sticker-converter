# 🐾 TG 贴纸转换器（TG Sticker Converter）

将 Telegram 的静态、动态与视频贴纸（`.webp` / `.webm` / `.tgs` / `.mp4`）本地转换为 QQ、微信可直接使用的无损 PNG 与透明 GIF，同时内置 **B 站公开视频与纯音频下载专区**，支持将下载的 B 站视频一键转成 GIF 表情包。

支持 **Android 手机端** 与 **Windows 桌面端**，纯本地离线转换、免费开源、无广告。

## 格式与媒体支持

| 来源 / 格式 | 输出格式 | 特性 |
| --- | --- | --- |
| 静态 `.webp` | 无损 `.png` | 保留原分辨率与透明背景 |
| 动态 `.webp` | 透明 `.gif` | 逐帧解码 + FFmpeg 双通道调色板优化 |
| 矢量 `.tgs` | 透明 `.gif` | Lottie 矢量渲染 + FFmpeg 调色板 + 微信体积压制 |
| 视频 `.webm` / `.mp4` | 透明 `.gif` | `libvpx-vp9` 解码保留透明通道，支持微信 ≤500KB / ≤1MB 自动压制 |
| B 站公开视频（BV / av / 短链） | `.mp4` / `.m4a` / `.mp3` / `.flac` / `.wav` | 免登录支持 720P + 纯音频；登录解锁 1080P+ / 1080P60 / 4K，支持多P与高清封面 |

同时支持 `addstickers` 贴纸包与 `addemoji` 自定义小表情包链接。

## 主要功能（v1.2.0）

### Android 手机版（v1.2.0）
- **TG 贴纸全格式转换**：切回 App 自动识别剪贴板里的 TG 贴纸或 B 站视频链接，也支持系统分享唤起；解析后 3 列缩略图网格勾选、多选批量直发 QQ/微信、支持同时保留原始贴纸文件
- **微信动图体积自动压制**：支持设置 `不限制` / `≤ 1 MB` / `≤ 500 KB`，超限时自动渐进压缩，发送与收藏微信表情不再报「文件过大」
- **B 站视频 / 纯音频下载专区**：
  - 支持直接粘贴 B 站 App 分享文案、`b23.tv` 短链、BV/av 号，展示 16:9 高清封面、UP 主信息与多 P 切换，右上角一键「存封面」
  - **便捷登录解锁 1080P+ / 4K**：内置官方手机网页直接登录（短信/密码）与官方扫码登录（支持单机「存图扫一扫」），登录凭证仅存于手机本地
  - **独立纯音频下载模式**：支持 Hi-Res / 192K / 132K / 64K 音轨，导出 `M4A 原声` / `FLAC 无损` / `WAV 通用`，自动写入曲名与 UP 主标签并入库系统音乐目录
  - 下载完成的 MP4 支持一键 **「转 GIF」** 直送本地转换页
- **五大目录分类归档**：`Pictures/TG贴纸转换`、`Download/TG贴纸原始文件`、`Movies/B站下载/视频`、`Music/B站下载/音频`、`Pictures/B站下载/封面`，各分类均支持在设置中自定义文件夹
- **安全与体验加固**：永久正式 Release 签名、`arm64-v8a` 瘦身包、支持 HTTP & SOCKS5 手动代理、日志/报错自动脱敏、`allowBackup="false"`、兼容 Android 8.0 ~ Android 15（16KB 页对齐）

### Windows 桌面版（v1.2.0）
- 单文件免安装，内置 `ffmpeg` 与 `rlottie`，双击即用
- **画质全面看齐手机端**：动态 `.webp` 与 `.tgs` 全面升级为 FFmpeg `palettegen + paletteuse` 双通道调色板编码，并新增 **微信动图体积自动压制**
- **完整集成 B 站视频 / 纯音频下载**：
  - 支持 **官方二维码扫码登录**（手机 B 站扫一扫即刻解锁 1080P+ / 4K）
  - 独立纯音频下载额外支持 **MP3 320K** 以及 **M4A / FLAC / WAV**，自动写入歌名与 UP 主元数据
  - 16:9 封面预览、多 P 选择、一键保存高清封面、一键 **「发送到本地转 GIF」**
- **智能剪贴板检测 & 五大分类保存目录**：切回窗口自动识别剪贴板里的 TG 贴纸 / B 站视频链接；按图片/原文件/B站视频/B站音频/B站封面分类管理并可分别自定义路径
- 支持拖放文件或文件夹批量转换、自动合并 Windows 系统代理与环境变量代理、日志与报错自动脱敏

## 下载与使用

1. 前往本仓库右侧 **Releases** 页面下载：
   - 安卓手机：`TG-Sticker-Converter-v1.2.0-arm64.apk`
   - Windows 电脑：`TG-Sticker-Converter-v1.2.0-Windows-x64.exe`
   > **升级提示**：Android 端自 `v1.2.0` 起已切换为永久正式 Release 签名。此前安装过 `v1.1.0` 的用户请先卸载旧版再安装 `v1.2.0`（已保存到相册/下载目录的文件不受影响）；后续所有版本均可直接覆盖升级。
2. 如需通过链接下载 Telegram 贴纸包，可在 Telegram 找 `@BotFather` 发送 `/newbot` 免费创建一个 Bot，把得到的 Token 填入软件设置中即可（Bot 仅读取公开贴纸包，请妥善保管 Token，泄露可发送 `/revoke` 重置）。

## 从源码构建

### Windows 桌面版（`app/`）
需要 Python 3.10+ 与 `ffmpeg`：
```powershell
pip install pillow rlottie-python tkinterdnd2 qrcode pyinstaller
powershell -ExecutionPolicy Bypass -File app\build.ps1
```

### Android 手机版（`android/`）
需要 JDK 17 与 Android SDK 35（已内置 Gradle Wrapper）：
```bash
cd android
./gradlew assembleRelease
```
> 若需使用自己的正式签名，在 `android/` 下创建 `keystore.properties`（包含 `storeFile` / `storePassword` / `keyAlias` / `keyPassword`）；未配置时会自动回退到 debug 签名方便本地调试。

## 目录说明

- `app/`：Windows 图形界面源码与打包脚本
- `android/`：Android Kotlin + Jetpack Compose 工程
- `tg_sticker_convert.py`：命令行脚本版

## 开源协议

本项目基于 GPL-3.0 协议开源（详见 `LICENSE`）。
