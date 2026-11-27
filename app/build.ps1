# 打包为单文件 exe（需要: pip install pyinstaller tkinterdnd2 rlottie-python pillow）
$ErrorActionPreference = "Continue"  # PyInstaller 把日志写到 stderr，不能用 Stop
Set-Location $PSScriptRoot
$ffmpeg = (Get-Command ffmpeg).Source
python -m PyInstaller --noconfirm --clean --onefile --windowed `
  --name "TG贴纸转换器" `
  --icon icon.ico `
  --add-data "icon.ico;." `
  --add-binary "$ffmpeg;." `
  --collect-all tkinterdnd2 `
  --collect-all rlottie_python `
  sticker_gui.py
Write-Host "输出: $PSScriptRoot\dist\TG贴纸转换器.exe"
