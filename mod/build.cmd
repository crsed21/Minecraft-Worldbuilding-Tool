@echo off
rem Builds with the Gradle wrapper; uses the local portable toolchain when available.
rem Usage: build.cmd            -> build\libs\npcstudio-<version>.jar
rem        build.cmd runClient  -> launch a test Minecraft with the mod
setlocal
set "ROOT=%~dp0.."
if exist "%ROOT%\.tools\jdk-17\bin\java.exe" set "JAVA_HOME=%ROOT%\.tools\jdk-17"
if "%~1"=="" (set "TASKS=build") else (set "TASKS=%*")
if exist "%ROOT%\.tools\gradle-8.10\bin\gradle.bat" (
    set "GRADLE_USER_HOME=%ROOT%\.tools\gradle-home"
    call "%ROOT%\.tools\gradle-8.10\bin\gradle.bat" -p "%~dp0." %TASKS%
) else (
    call "%~dp0gradlew.bat" -p "%~dp0." %TASKS%
)
exit /b %errorlevel%
