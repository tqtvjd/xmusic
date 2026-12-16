@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion

pushd "%~dp0.."
if errorlevel 1 (
    echo [错误] 无法切换到项目根目录。
    pause
    exit /b 1
)

echo ==================================================
echo   XMusic - 一键构建 Debug APK
echo ==================================================
echo.

call "%CD%\gradlew.bat" :composeApp:assembleDebug %*
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if not "%EXIT_CODE%"=="0" (
    echo [失败] Debug APK 构建失败，退出码：%EXIT_CODE%
    popd
    pause
    exit /b %EXIT_CODE%
)

set "APK_PATH=%CD%\composeApp\build\outputs\apk\debug\composeApp-debug.apk"
echo [成功] Debug APK 构建完成！
echo 输出路径：%APK_PATH%
echo.

popd
pause
exit /b 0
