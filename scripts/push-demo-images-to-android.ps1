# Push AIVision demo images to Android emulator gallery.
# Run from repo root: .\scripts\push-demo-images-to-android.ps1

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path $PSScriptRoot -Parent
$SourceDir = Join-Path $RepoRoot "AIVision\assets\Images"
$TargetDir = "/sdcard/Pictures/WFM-Demo"

if (-not (Test-Path -LiteralPath $SourceDir)) {
    throw "Demo images folder not found: $SourceDir"
}
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    throw "adb not found. Add Android platform-tools to PATH."
}
if (-not ((& adb devices) | Where-Object { $_ -match "^\S+\s+device$" })) {
    throw "No emulator/device connected."
}

& adb shell mkdir -p $TargetDir | Out-Null
$images = Get-ChildItem -LiteralPath $SourceDir -File | Where-Object { $_.Extension -match '^\.(jpe?g|png|webp|gif)$' }

Write-Host "Pushing $($images.Count) images to $TargetDir ..." -ForegroundColor Cyan
foreach ($img in $images) {
    Write-Host "  $($img.Name)"
    & adb push $img.FullName "$TargetDir/$($img.Name)"
}

Write-Host "Done. In emulator: Files app -> Pictures -> WFM-Demo" -ForegroundColor Green
Write-Host "Or tap the purple Demo button in the WFM app (no gallery needed)." -ForegroundColor Yellow
