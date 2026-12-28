@echo off
rem Android Automotive 9 emulator with cluster and HUD screens and the car app installed.
cd /d "%~dp0"
python tools\emu.py start --window --wait 300 || goto bad
python tools\emu.py app || goto bad
start "" pythonw tools\emu.py view
exit /b 0
:bad
pause
exit /b 1
