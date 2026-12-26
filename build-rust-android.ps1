# Cross-compiles rust-core into native Android ARM64 library (libchester_detox_core.so)
$ErrorActionPreference = "Stop"

$sdk = "$env:LOCALAPPDATA\Android\Sdk"
$ndkRoot = Join-Path $sdk "ndk"

if (-not (Test-Path $ndkRoot) -or -not (Get-ChildItem $ndkRoot -Directory -ErrorAction SilentlyContinue)) {
    Write-Host "Android NDK kuruluyor (sdkmanager)..." -ForegroundColor Cyan
    & "$sdk\cmdline-tools\latest\bin\sdkmanager.bat" "ndk;27.2.12479018"
}

$ndkDir = (Get-ChildItem $ndkRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
$clang = Join-Path $ndkDir "toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android26-clang.cmd"

Write-Host "Rust aarch64-linux-android hedefi ekleniyor..." -ForegroundColor Cyan
rustup target add aarch64-linux-android

$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $clang
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS = "-C link-arg=-Wl,-z,max-page-size=16384"
Push-Location "$PSScriptRoot\rust-core"
try {
    cargo build --release --target aarch64-linux-android
} finally {
    Pop-Location
}

$outDir = "$PSScriptRoot\android-app\app\src\main\jniLibs\arm64-v8a"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
Copy-Item "$PSScriptRoot\rust-core\target\aarch64-linux-android\release\libchester_detox_core.so" "$outDir\libchester_detox_core.so" -Force

Write-Host "TAMAM! Native Rust Android kütüphanesi kopyalandı: $outDir\libchester_detox_core.so" -ForegroundColor Green
