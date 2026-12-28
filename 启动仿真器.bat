@echo off
rem Desktop simulator. Same core code as the car APK.
cd /d "%~dp0"
set "J="
for /d %%d in (toolchain\jdk\*) do if exist "%%d\bin\javaw.exe" set "J=%%d\bin\javaw.exe"
if not defined J set "J=javaw"
if not exist dist\cockpit-sim.jar python tools\build.py sim
start "" "%J%" -Dfile.encoding=UTF-8 -jar dist\cockpit-sim.jar --home "%CD%" %*
