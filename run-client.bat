@echo off
rem Glory Forge development client launcher (NeoForge 1.21.1 / Windows).
rem The real logic lives in tools\run-client.ps1: it locates JDK 21 (or
rem downloads it once from a mirror), makes non-ASCII paths safe for Gradle
rem and finally runs: gradlew.bat runClient --no-configuration-cache
rem
rem Run "run-client.bat --help" for all options.

setlocal
set "ROOT=%~dp0"
set "PS1=%ROOT%tools\run-client.ps1"

if not exist "%PS1%" (
    echo [GloryForge] Missing launcher script: "%PS1%"
    pause
    exit /b 1
)

where powershell.exe >nul 2>nul
if errorlevel 1 (
    echo [GloryForge] Windows PowerShell 5.1 or newer is required.
    pause
    exit /b 1
)

powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File "%PS1%" %*
set "RC=%ERRORLEVEL%"
endlocal & exit /b %RC%
