@echo off
chcp 65001 >nul <nul
setlocal enabledelayedexpansion
cd /d "%~dp0"
set "ADB=%~dp0toolchain\sdk\platform-tools\adb.exe"
rem 用单独的端口，不影响电脑上别的模拟器和手机
set "ANDROID_ADB_SERVER_PORT=5039"

echo ============================================
echo    坦克400 车机 ADB 连接助手（只读，安全）
echo ============================================
echo.
echo 先让车机和这台电脑在同一个网络里，任选一种：
echo   1) 最省事：打开【车机的热点】，让这台电脑连这个热点；
echo   2) 或者：手机开热点，车机和电脑都连这个手机热点；
echo   3) 或者：车机和电脑连同一个 Wi-Fi。
echo.
echo 车机 IP 在哪看：车机「设置 - WLAN / 热点」里。
echo 如果电脑连的是车机热点，车机 IP 就是电脑这边的「默认网关」。
echo.
set "IP="
set /p IP=输入车机 IP:
echo.
if not defined IP echo 没有填 IP，什么也没做。
if not defined IP goto end
echo 连接 %IP%:5555 ...
"%ADB%" connect %IP%:5555
echo.
echo ── 现在去【车机屏幕】点一下「允许 USB 调试」／「允许」 ──
echo （别的坦克400车主说，勾了「一律允许」也记不住，每次新连、重启后要再点一下。）
echo.
pause
echo.
"%ADB%" devices
echo.
echo 上面那行是  %IP%:5555   device   就连上了。
echo   · offline        = 还没在车机屏幕点允许，点完再跑一次本脚本
echo   · 没有这行/refused = 车机没开 USB 调试，或者这个口不通，要先在车机上打开
echo.
set /p GRAB=连上了的话，要不要抓一份车机信息发给对话？(Y/N):
if /i "!GRAB!"=="Y" goto grab
goto end

:grab
set "OUT=%~dp0车机信息"
rd /s /q "!OUT!" 2>nul
mkdir "!OUT!" 2>nul
echo.
echo 抓取中（全部只读，不改车机任何东西）...
"%ADB%" -s %IP%:5555 shell getprop                              > "!OUT!\getprop.txt"         2>&1
"%ADB%" -s %IP%:5555 shell dumpsys display                      > "!OUT!\display.txt"         2>&1
"%ADB%" -s %IP%:5555 shell dumpsys SurfaceFlinger               > "!OUT!\surfaceflinger.txt"  2>&1
"%ADB%" -s %IP%:5555 shell dumpsys -l                          > "!OUT!\services.txt"        2>&1
"%ADB%" -s %IP%:5555 shell pm list packages                     > "!OUT!\packages.txt"        2>&1
"%ADB%" -s %IP%:5555 shell "wm size; wm density"                > "!OUT!\wm.txt"              2>&1
"%ADB%" -s %IP%:5555 shell dumpsys car_service                  > "!OUT!\car_service.txt"     2>&1
"%ADB%" -s %IP%:5555 shell dumpsys SurfaceFlinger --display-id  > "!OUT!\displays-sf.txt"     2>&1
"%ADB%" -s %IP%:5555 shell logcat -d -t 3000                    > "!OUT!\logcat.txt"          2>&1
powershell -NoProfile -Command "Compress-Archive -Force -Path '!OUT!\*' -DestinationPath '%~dp0车机信息.zip'"
echo.
echo 好了：%~dp0车机信息.zip
echo 把这个 zip 拖进对话就行，我拿它把仪表/HUD/中控的真实屏号和尺寸填进配置。
goto end

:end
echo.
pause
