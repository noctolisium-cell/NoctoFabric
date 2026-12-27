@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

echo === NoctoFabric Core Build [MC 26.4.1 / Gradle 9.8.0 Kotlin DSL / Java 25] ===
echo.

rem 1. Remove legacy Groovy .gradle files so Gradle uses Kotlin DSL (*.gradle.kts)
if exist "build.gradle" del /f /q "build.gradle"
if exist "settings.gradle" del /f /q "settings.gradle"
if exist "nocto-agent\build.gradle" del /f /q "nocto-agent\build.gradle"
if exist "nocto-api\build.gradle" del /f /q "nocto-api\build.gradle"
if exist "nocto-bootstrap\build.gradle" del /f /q "nocto-bootstrap\build.gradle"
if exist "nocto-core\build.gradle" del /f /q "nocto-core\build.gradle"

rem 2. Verify Gradle Wrapper is present (keeps gradle-wrapper.properties at 9.8.0)
if not exist "gradlew.bat" (
    echo [ERROR] gradlew.bat not found in project root.
    pause
    exit /b 1
)

:check_rust
where cargo >nul 2>&1
if errorlevel 1 goto :skip_rust

echo.
echo [RUST] Building nocto-native release...
pushd "nocto-native"
cargo build --release
set "RUST_ERR=%errorlevel%"
popd
if not "%RUST_ERR%"=="0" goto :rust_fail

if exist "nocto-native\target\release\nocto_core.dll" (
    if not exist "nocto-core\src\main\resources\natives\windows-x86_64" mkdir "nocto-core\src\main\resources\natives\windows-x86_64"
    copy /y "nocto-native\target\release\nocto_core.dll" "nocto-core\src\main\resources\natives\windows-x86_64\nocto_core.dll" >nul
    echo [RUST] Embedded nocto_core.dll into nocto-core resources
)
goto :run_gradle

:skip_rust
echo [RUST] cargo not found - continuing in Java Fallback mode

:run_gradle
echo.
set "JDK25_HOME="
if defined JAVA_HOME (
    echo %JAVA_HOME% | findstr /i "25" >nul
    if not errorlevel 1 if exist "%JAVA_HOME%\bin\java.exe" set "JDK25_HOME=%JAVA_HOME%"
)
if not defined JDK25_HOME call :find_jdk25 "%USERPROFILE%\.jdks"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\Eclipse Adoptium"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\Java"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\Microsoft"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\Zulu"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\BellSoft"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\Amazon Corretto"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\JetBrains"
if not defined JDK25_HOME call :find_jdk25 "C:\Program Files\Semeru"
if not defined JDK25_HOME call :find_jdk25 "D:\Java"
if not defined JDK25_HOME call :find_jdk25 "D:\jdks"

if not defined JDK25_HOME goto :no_jdk25
set "JAVA_HOME=%JDK25_HOME%"
set "PATH=%JAVA_HOME%\bin;%PATH%"
echo [JAVA] Using JDK 25: %JAVA_HOME%

if exist "..\NoctoFabricAPI\build.gradle.kts" (
    echo [GRADLE] Publishing :nocto-loader to Maven Local for NoctoFabricAPI...
    call gradlew.bat :nocto-loader:publishToMavenLocal -PnoBump -PskipNoctoApi=true --stacktrace
    if not "!errorlevel!"=="0" goto :gradle_fail

    if not exist "..\NoctoFabricAPI\gradle\wrapper" mkdir "..\NoctoFabricAPI\gradle\wrapper"
    if exist "gradle\wrapper\gradle-wrapper.jar" copy /y "gradle\wrapper\gradle-wrapper.jar" "..\NoctoFabricAPI\gradle\wrapper\gradle-wrapper.jar" >nul
    if exist "gradlew.bat" copy /y "gradlew.bat" "..\NoctoFabricAPI\gradlew.bat" >nul

    echo.
    echo [API] Building latest NoctoFabricAPI before packaging installer...
    pushd "..\NoctoFabricAPI"
    call gradlew.bat build publishToMavenLocal --stacktrace
    set "API_ERR=!errorlevel!"
    popd
    if not "!API_ERR!"=="0" goto :api_fail
    echo.
)

echo [GRADLE] Running gradlew.bat build publishToMavenLocal --stacktrace ...
call gradlew.bat build publishToMavenLocal --stacktrace
if not "%errorlevel%"=="0" goto :gradle_fail

rem Read current core_version dynamically from gradle.properties
set "CORE_VERSION="
for /f "usebackq tokens=1,2 delims==" %%A in ("gradle.properties") do (
    if "%%A"=="core_version" set "CORE_VERSION=%%B"
)
if not defined CORE_VERSION (
    echo [ERROR] Could not read core_version from gradle.properties
    pause
    exit /b 1
)

echo.
where cargo >nul 2>&1
if errorlevel 1 goto :skip_exe
set "NOCTO_INSTALLER_JAR=%CD%\nocto-installer\build\libs\NoctoFabric-installer-%CORE_VERSION%.jar"
echo [EXE] Building standalone NoctoFabric-installer-%CORE_VERSION%.exe (embedding %NOCTO_INSTALLER_JAR%)...
pushd "nocto-installer-exe"
cargo build --release
set "EXE_ERR=%errorlevel%"
popd
if not "%EXE_ERR%"=="0" goto :exe_fail
if not exist "dist" mkdir "dist"
copy /y "nocto-installer-exe\target\release\NoctoFabric-installer.exe" "dist\NoctoFabric-installer-%CORE_VERSION%.exe" >nul
copy /y "nocto-installer-exe\target\release\NoctoFabric-installer.exe" "dist\NoctoFabric-installer.exe" >nul
rem Keep only the latest 3 versioned installer EXEs in dist\
for /f "skip=3 delims=" %%F in ('dir /b /o-d "dist\NoctoFabric-installer-*.exe" 2^>nul') do (
    echo [CLEANUP] Removing old installer EXE: dist\%%F
    del /f /q "dist\%%F" >nul 2>&1
)
echo [EXE] Built: D:\NoctoFabric\dist\NoctoFabric-installer-%CORE_VERSION%.exe
echo [EXE] Latest alias: D:\NoctoFabric\dist\NoctoFabric-installer.exe

:skip_exe
echo.
echo === Built Artifacts ===
for %%D in (nocto-loader nocto-api nocto-core nocto-agent nocto-bootstrap nocto-installer) do (
    if exist "%%D\build\libs" (
        for %%J in ("%%D\build\libs\*.jar") do echo   -^> %%~fJ
    )
)
if exist "dist\NoctoFabric-installer-%CORE_VERSION%.exe" echo   -^> %CD%\dist\NoctoFabric-installer-%CORE_VERSION%.exe
echo.
echo [DONE] Build succeeded!
pause
exit /b 0

:find_jdk25
if defined JDK25_HOME exit /b 0
if not exist "%~1" exit /b 0
for /d %%D in ("%~1\*25*") do (
    if exist "%%~fD\bin\java.exe" (
        set "JDK25_HOME=%%~fD"
        exit /b 0
    )
)
exit /b 0

:no_jdk25
echo [ERROR] JDK 25 was not found automatically.
echo Set JAVA_HOME to your temurin-25 folder and run build-core.bat again, for example:
echo   set JAVA_HOME=C:\Users\%USERNAME%\.jdks\temurin-25
echo   build-core.bat
pause
exit /b 1

:rust_fail
echo.
echo [ERROR] Rust build failed with exit code %RUST_ERR%.
pause
exit /b %RUST_ERR%

:gradle_fail
echo.
echo [ERROR] Gradle build failed with exit code %errorlevel%.
pause
exit /b %errorlevel%

:api_fail
echo.
echo [ERROR] NoctoFabricAPI build failed with exit code %API_ERR%.
pause
exit /b %API_ERR%

:exe_fail
echo.
echo [ERROR] EXE installer build failed with exit code %EXE_ERR%.
pause
exit /b %EXE_ERR%
