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
echo   XMusic - 一键构建并验签 Release APK
echo ==================================================
echo.

where pwsh >nul 2>&1
if errorlevel 1 (
    echo [错误] 未检测到 PowerShell 7 ^(pwsh^)，scripts\build-release.ps1 需要 pwsh 7.0+。
    echo 请安装 PowerShell 7 后重试。
    popd
    pause
    exit /b 1
)

pwsh -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-release.ps1" %*
set "EXIT_CODE=%ERRORLEVEL%"

echo.
if not "%EXIT_CODE%"=="0" (
    echo [失败] Release APK 构建失败，退出码：%EXIT_CODE%
    popd
    pause
    exit /b %EXIT_CODE%
)

echo [成功] Release APK 构建与签名校验完成！
echo 归档目录：%CD%\_reference\release
echo.

popd
pause
exit /b 0
