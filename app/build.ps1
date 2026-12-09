# 打包为单文件 Windows exe（需要: pip install pyinstaller tkinterdnd2 rlottie-python pillow qrcode）
$ErrorActionPreference = "Continue"  # PyInstaller 把日志写到 stderr，不能用 Stop
Set-Location $PSScriptRoot
$ffmpeg = (Get-Command ffmpeg).Source
python -m PyInstaller --noconfirm --clean --onefile --windowed `
  --name "TG-Sticker-Converter-v1.2.0-Windows-x64" `
  --icon icon.ico `
  --add-data "icon.ico;." `
  --add-binary "$ffmpeg;." `
  --collect-all tkinterdnd2 `
  --collect-all rlottie_python `
  --collect-all qrcode `
  sticker_gui.py

$distExe = Join-Path $PSScriptRoot "dist\TG-Sticker-Converter-v1.2.0-Windows-x64.exe"
$rootDir = Split-Path -Parent $PSScriptRoot
if (Test-Path $distExe) {
    Copy-Item $distExe (Join-Path $rootDir "TG-Sticker-Converter-v1.2.0-Windows-x64.exe") -Force
    Copy-Item $distExe (Join-Path $rootDir "TG贴纸转换器.exe") -Force
    Write-Host "输出成功:"
    Write-Host "  $(Join-Path $rootDir 'TG-Sticker-Converter-v1.2.0-Windows-x64.exe')"
    Write-Host "  $(Join-Path $rootDir 'TG贴纸转换器.exe')"
} else {
    Write-Error "未找到打包输出：$distExe"
    exit 1
}
