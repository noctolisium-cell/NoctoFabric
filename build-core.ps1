$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

Write-Host "=== NoctoFabric Core Build (MC 26.4.1 / Gradle 9.8.0 Kotlin DSL / Java 25) ===" -ForegroundColor Cyan

# 1. Удаляем старые Groovy-файлы .gradle, чтобы Gradle использовал исключительно Kotlin DSL (*.gradle.kts)
$legacyGroovy = @(
    "build.gradle",
    "settings.gradle",
    "nocto-agent\build.gradle",
    "nocto-api\build.gradle",
    "nocto-bootstrap\build.gradle",
    "nocto-core\build.gradle"
)
foreach ($f in $legacyGroovy) {
    if (Test-Path $f) {
        Remove-Item -Force $f
        Write-Host "[CLEAN] Удалён legacy-файл: $f" -ForegroundColor DarkGray
    }
}

# 2. Копируем Gradle Wrapper (gradlew.bat, gradlew, gradle-wrapper.jar), не трогая gradle-wrapper.properties (9.8.0)
$wrapperSource = "D:\epic-siege-upgraded-26.4.1-fabric"
if (-not (Test-Path "gradlew.bat") -and (Test-Path "$wrapperSource\gradlew.bat")) {
    Copy-Item "$wrapperSource\gradlew.bat" "gradlew.bat" -Force
    Copy-Item "$wrapperSource\gradlew" "gradlew" -Force
    New-Item -ItemType Directory -Force -Path "gradle\wrapper" | Out-Null
    Copy-Item "$wrapperSource\gradle\wrapper\gradle-wrapper.jar" "gradle\wrapper\gradle-wrapper.jar" -Force
    Write-Host "[WRAPPER] Скопирован Gradle Wrapper (gradle-wrapper.properties сохранён на 9.8.0)" -ForegroundColor Green
}

# 3. Сборка нативного Rust-движка nocto-native (если установлен cargo)
if (Get-Command cargo -ErrorAction SilentlyContinue) {
    Write-Host "`n[RUST] Компиляция nocto-native (--release)..." -ForegroundColor Yellow
    Push-Location "nocto-native"
    cargo build --release
    Pop-Location

    $dllSrc = "nocto-native\target\release\nocto_native.dll"
    if (Test-Path $dllSrc) {
        $nativeDest = "nocto-core\src\main\resources\natives\windows-x86_64"
        New-Item -ItemType Directory -Force -Path $nativeDest | Out-Null
        Copy-Item $dllSrc "$nativeDest\nocto_native.dll" -Force
        Write-Host "[RUST] nocto_native.dll встроен в $nativeDest" -ForegroundColor Green
    }
} else {
    Write-Host "[RUST] cargo не найден — сборка продолжится в режиме Java Fallback (всё будет работать без DLL)." -ForegroundColor DarkYellow
}

# 4. Сборка всех Java-модулей ядра через Gradle 9.8.0 Kotlin DSL
Write-Host "`n[GRADLE] Запуск .\gradlew.bat build ..." -ForegroundColor Yellow
.\gradlew.bat build --stacktrace

Write-Host "`n=== Готовые артефакты ядра ===" -ForegroundColor Cyan
Get-ChildItem -Recurse -Path "nocto-*\build\libs\*.jar" | Where-Object { $_.Name -notlike "*-sources.jar" } | ForEach-Object {
    Write-Host "  -> $($_.FullName)" -ForegroundColor Green
}
