@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

echo === NoctoFabric Public Maven Publisher (GitHub Pages) ===
echo.

set "MAVEN_DIR=%~1"
if not defined MAVEN_DIR set "MAVEN_DIR=%~dp0..\NoctoMaven"
for %%I in ("%MAVEN_DIR%") do set "MAVEN_DIR=%%~fI"

if not exist "%MAVEN_DIR%" mkdir "%MAVEN_DIR%"
echo [MAVEN] Target directory: %MAVEN_DIR%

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
if not defined JDK25_HOME call :find_jdk25 "D:\Java"
if not defined JDK25_HOME call :find_jdk25 "D:\jdks"

if not defined JDK25_HOME (
    echo [ERROR] JDK 25 not found. Set JAVA_HOME to JDK 25 and retry.
    pause
    exit /b 1
)
set "JAVA_HOME=%JDK25_HOME%"
set "PATH=%JAVA_HOME%\bin;%PATH%"
echo [JAVA] Using JDK 25: %JAVA_HOME%
echo.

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

echo [1/3] Publishing NoctoFabric (%CORE_VERSION%): nocto-patch, nocto-loader, nocto-api, nocto-core...
call gradlew.bat ^
    :nocto-patch:publishAllPublicationsToNoctoPagesRepository ^
    :nocto-loader:publishAllPublicationsToNoctoPagesRepository ^
    :nocto-api:publishAllPublicationsToNoctoPagesRepository ^
    :nocto-core:publishAllPublicationsToNoctoPagesRepository ^
    -PnoBump -PnoctoMavenDir="%MAVEN_DIR%" --stacktrace
if not "%errorlevel%"=="0" goto :fail

if not exist "..\NoctoFabricAPI\build.gradle.kts" goto :gen_index
echo.
echo [2/3] Publishing NoctoFabricAPI [%API_VERSION%]: noctofabric-api, nocto-fabric-compat...
pushd "..\NoctoFabricAPI"
call gradlew.bat publishAllPublicationsToNoctoPagesRepository :nocto-fabric-compat:publishAllPublicationsToNoctoPagesRepository -PnoBump -PnoctoMavenDir="%MAVEN_DIR%" --stacktrace
set "API_ERR=!errorlevel!"
popd
if not "!API_ERR!"=="0" goto :fail

:gen_index

echo.
echo [3/3] Generating .nojekyll and index.html in %MAVEN_DIR%...
type nul > "%MAVEN_DIR%\.nojekyll"

set "IDX=%MAVEN_DIR%\index.html"
>  "%IDX%" echo ^<!DOCTYPE html^>
>> "%IDX%" echo ^<html lang="en"^>
>> "%IDX%" echo ^<head^>
>> "%IDX%" echo   ^<meta charset="UTF-8"^>
>> "%IDX%" echo   ^<meta name="viewport" content="width=device-width, initial-scale=1.0"^>
>> "%IDX%" echo   ^<title^>NoctoFabric Maven Repository^</title^>
>> "%IDX%" echo   ^<style^>
>> "%IDX%" echo     body { font-family: system-ui, -apple-system, sans-serif; background: #0f1218; color: #e6edf3; max-width: 780px; margin: 48px auto; padding: 0 20px; line-height: 1.6; }
>> "%IDX%" echo     h1 { color: #7ee787; margin-bottom: 4px; }
>> "%IDX%" echo     code, pre { background: #161b22; border: 1px solid #30363d; border-radius: 6px; font-family: Consolas, monospace; }
>> "%IDX%" echo     code { padding: 2px 6px; }
>> "%IDX%" echo     pre { padding: 14px; overflow-x: auto; }
>> "%IDX%" echo     a { color: #58a6ff; }
>> "%IDX%" echo     .meta { color: #8b949e; margin-top: 0; }
>> "%IDX%" echo   ^</style^>
>> "%IDX%" echo ^</head^>
>> "%IDX%" echo ^<body^>
>> "%IDX%" echo   ^<h1^>NoctoFabric Maven Repository^</h1^>
>> "%IDX%" echo   ^<p class="meta"^>Official static Maven repository for ^<a href="https://github.com/noctolisium-cell/NoctoFabric"^>NoctoFabric^</a^> and ^<a href="https://github.com/noctolisium-cell/NoctoFabricAPI"^>NoctoFabricAPI^</a^> (MC 26.4.1 / Java 25).^<^/p^>
>> "%IDX%" echo   ^<h2^>Gradle (Kotlin DSL)^</h2^>
>> "%IDX%" echo   ^<pre^>repositories {
>> "%IDX%" echo     maven("https://noctolisium-cell.github.io/maven/")
>> "%IDX%" echo     mavenCentral()
>> "%IDX%" echo }
>> "%IDX%" echo.
>> "%IDX%" echo dependencies {
>> "%IDX%" echo     compileOnly("com.noctolisium.noctofabric:nocto-api:%CORE_VERSION%")
>> "%IDX%" echo     compileOnly("com.noctolisium.noctofabricapi:noctofabric-api:%API_VERSION%")
>> "%IDX%" echo }^</pre^>
>> "%IDX%" echo   ^<h2^>Published Artifacts^</h2^>
>> "%IDX%" echo   ^<ul^>
>> "%IDX%" echo     ^<li^>^<code^>com.noctolisium.noctofabric:nocto-api:%CORE_VERSION%^</code^>^</li^>
>> "%IDX%" echo     ^<li^>^<code^>com.noctolisium.noctofabric:nocto-loader:%CORE_VERSION%^</code^>^</li^>
>> "%IDX%" echo     ^<li^>^<code^>com.noctolisium.noctofabric:nocto-patch:%CORE_VERSION%^</code^>^</li^>
>> "%IDX%" echo     ^<li^>^<code^>com.noctolisium.noctofabric:nocto-core:%CORE_VERSION%^</code^>^</li^>
>> "%IDX%" echo     ^<li^>^<code^>com.noctolisium.noctofabricapi:noctofabric-api:%API_VERSION%^</code^>^</li^>
>> "%IDX%" echo     ^<li^>^<code^>com.noctolisium.noctofabricapi:nocto-fabric-compat:%API_VERSION%^</code^>^</li^>
>> "%IDX%" echo   ^</ul^>
>> "%IDX%" echo ^</body^>
>> "%IDX%" echo ^</html^>

echo.
echo === DONE ===
echo Artifacts published to: %MAVEN_DIR%
echo Commit and push %MAVEN_DIR% to your public GitHub repository "maven" and enable GitHub Pages.
pause
exit /b 0

:find_jdk25
if not exist "%~1" exit /b 0
for /d %%D in ("%~1\*25*") do (
    if exist "%%~D\bin\java.exe" (
        set "JDK25_HOME=%%~D"
        exit /b 0
    )
)
exit /b 0

:fail
echo.
echo [ERROR] Maven publish failed! Check the Gradle output above.
pause
exit /b 1
