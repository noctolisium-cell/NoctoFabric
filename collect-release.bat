@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

set "CORE_VERSION="
for /f "usebackq tokens=1,2 delims==" %%A in ("gradle.properties") do (
    if "%%A"=="core_version" set "CORE_VERSION=%%B"
)

set "API_VERSION="
if exist "..\NoctoFabricAPI\gradle.properties" (
    for /f "usebackq tokens=1,2 delims==" %%A in ("..\NoctoFabricAPI\gradle.properties") do (
        if "%%A"=="api_version" set "API_VERSION=%%B"
    )
)

set "CORE_OUT=%~dp0dist\release-core"
set "API_OUT=%~dp0dist\release-api"

if exist "%CORE_OUT%" rmdir /s /q "%CORE_OUT%"
if exist "%API_OUT%" rmdir /s /q "%API_OUT%"
mkdir "%CORE_OUT%"
mkdir "%API_OUT%"

echo === Collecting NoctoFabric %CORE_VERSION% ===
copy /y "dist\NoctoFabric-installer-%CORE_VERSION%.exe" "%CORE_OUT%\" >nul
copy /y "nocto-installer\build\libs\NoctoFabric-installer-%CORE_VERSION%.jar" "%CORE_OUT%\" >nul
copy /y "nocto-core\build\libs\NoctoFabric-core-%CORE_VERSION%.jar" "%CORE_OUT%\" >nul
copy /y "nocto-agent\build\libs\nocto-agent-%CORE_VERSION%.jar" "%CORE_OUT%\" >nul

echo === Collecting NoctoFabricAPI %API_VERSION% ===
copy /y "..\NoctoFabricAPI\build\libs\NoctoFabricAPI-%API_VERSION%.jar" "%API_OUT%\" >nul
copy /y "..\NoctoFabricAPI\nocto-fabric-compat\build\libs\NoctoFabricAPI-fabric-compat-%API_VERSION%.jar" "%API_OUT%\" >nul

echo.
echo Done!
echo   Core release files: %CORE_OUT%
echo   API  release files: %API_OUT%
explorer "%CORE_OUT%"
explorer "%API_OUT%"
exit /b 0
