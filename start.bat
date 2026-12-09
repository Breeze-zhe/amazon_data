@echo off
setlocal enabledelayedexpansion
title Amazon Data - Start
set "ROOT=%~dp0"

echo ==========================================
echo   Amazon Data 启动
echo   项目目录: %ROOT%
echo ==========================================
echo.

rem ---------- 后端 ----------
netstat -ano | findstr /c:":8080 " | findstr /c:"LISTENING" >nul
if not errorlevel 1 (
    echo [跳过] 后端已在运行 ^(8080^)
    goto frontend
)

set "JARNAME="
for %%f in ("%ROOT%backend\target\amazon-data-backend-*.jar") do set "JARNAME=%%~nxf"

pushd "%ROOT%backend"
if defined JARNAME (
    echo [启动] 后端 jar: !JARNAME!
    start "AmazonData-backend" cmd /k java -jar target\!JARNAME!
) else (
    echo [启动] 未找到 jar，改用 mvn spring-boot:run
    start "AmazonData-backend" cmd /k mvn -s settings.xml spring-boot:run
)
popd

:frontend
rem ---------- 前端 ----------
netstat -ano | findstr /c:":5173 " | findstr /c:"LISTENING" >nul
if not errorlevel 1 (
    echo [跳过] 前端已在运行 ^(5173^)
    goto wait
)

echo [启动] 前端 Vite: npm run dev
pushd "%ROOT%frontend"
start "AmazonData-frontend" cmd /k npm run dev
popd

:wait
echo.
echo [等待] 正在等待服务就绪 ^(最多 90 秒^) ...
set /a waited=0
:waitloop
ping -n 3 127.0.0.1 >nul
netstat -ano | findstr /c:":8080 " | findstr /c:"LISTENING" >nul
set "B=%errorlevel%"
netstat -ano | findstr /c:":5173 " | findstr /c:"LISTENING" >nul
set "F=%errorlevel%"
if %B%==0 if %F%==0 goto ready
set /a waited+=2
if %waited% geq 90 goto overtime
goto waitloop

:ready
echo [就绪] 后端 8080 + 前端 5173 已启动，正在打开浏览器 ...
start "" http://localhost:5173/overview
echo.
echo 页面地址: http://localhost:5173/overview
echo 接口文档: http://localhost:8080/swagger-ui.html
echo 停止服务: 双击 stop.bat
ping -n 6 127.0.0.1 >nul
exit /b 0

:overtime
echo [超时] 服务未在 90 秒内就绪，请查看两个黑窗口里的日志
exit /b 1
