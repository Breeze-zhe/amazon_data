@echo off
setlocal enabledelayedexpansion
title Amazon Data - Stop
set "ROOT=%~dp0"

echo ==========================================
echo   Amazon Data 停止
echo   项目目录: %ROOT%
echo ==========================================
echo.

call :kill_port 8080 后端
call :kill_port 5173 前端

echo.
echo [清理] 关闭残留的命令行窗口 ...
taskkill /f /fi "WINDOWTITLE eq AmazonData-backend" >nul 2>&1
taskkill /f /fi "WINDOWTITLE eq AmazonData-frontend" >nul 2>&1

echo.
echo [完成] 已执行停止操作
ping -n 4 127.0.0.1 >nul
exit /b 0

rem ---------- 子过程：按端口结束进程 ----------
:kill_port
set "PORT=%~1"
set "NAME=%~2"
set "PIDS="
for /f "tokens=5" %%p in ('netstat -ano ^| findstr /c:":%PORT% " ^| findstr /c:"LISTENING"') do (
    echo !PIDS! | findstr /c:" %%p " >nul || set "PIDS=!PIDS! %%p "
)
if not defined PIDS (
    echo [跳过] %NAME% ^(端口 %PORT%^) 未在运行
    exit /b 0
)
for %%p in (!PIDS!) do (
    taskkill /f /pid %%p >nul 2>&1
    if errorlevel 1 (
        echo [失败] %NAME% PID %%p 结束失败，请以管理员身份重试
    ) else (
        echo [停止] %NAME% PID %%p
    )
)
exit /b 0
