@echo off
rem Launch the Glory Forge development client (NeoForge 1.21.1).
cd /d "%~dp0"
if exist "E:\java\jdk-21_windows-x64_bin\jdk-21.0.7\bin\java.exe" set "JAVA_HOME=E:\java\jdk-21_windows-x64_bin\jdk-21.0.7"
call gradlew.bat runClient --no-configuration-cache
pause
