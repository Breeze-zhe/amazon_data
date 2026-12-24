@echo off
setlocal enabledelayedexpansion
title Amazon Data - Start
set "ROOT=%~dp0"

echo ==========================================
echo   Amazon Data 启动
echo   项目目录: %ROOT%
echo ==========================================
echo.

rem ---------- 后端第一步：停掉旧进程，释放 jar 占用 ----------
netstat -ano | findstr /c:":8080 " | findstr /c:"LISTENING" >nul
if not errorlevel 1 (
    echo [停止] 检测到后端已在运行，先停止以释放 jar 文件 ...
    set "OLDPIDS="
    for /f "tokens=5" %%p in ('netstat -ano ^| findstr /c:":8080 " ^| findstr /c:"LISTENING"') do (
        echo !OLDPIDS! | findstr /c:" %%p " >nul || set "OLDPIDS=!OLDPIDS! %%p "
    )
    for %%p in (!OLDPIDS!) do (
        taskkill /f /pid %%p >nul 2>&1
        if not errorlevel 1 echo [停止] 后端 PID %%p
    )
    ping -n 3 127.0.0.1 >nul
)

rem ---------- 后端第二步：每次启动都重新打包，杜绝跑旧 jar ----------
echo.
echo [打包] mvn package -DskipTests 构建最新代码（首次约 1-2 分钟）...
pushd "%ROOT%backend"
call mvn -s settings.xml -DskipTests package
set "BUILD_RESULT=%errorlevel%"
popd
if not "%BUILD_RESULT%"=="0" (
    echo.
    echo [失败] 打包失败，服务未启动，请检查上面的错误信息。
    echo        常见原因：数据库连不上、依赖下载失败、代码编译错误。
    echo.
    pause
    exit /b 1
)
echo [打包] 完成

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
echo 本机地址: http://localhost:5173/overview
set "LANIP="
for /f "tokens=2 delims=:" %%a in ('ipconfig ^| findstr /c:"IPv4"') do (
    if not defined LANIP set "LANIP=%%a"
)
if defined LANIP set "LANIP=%LANIP: =%"
if defined LANIP echo 局域网地址: http://%LANIP%:5173/overview  （同一局域网内其他设备可用）
if defined LANIP echo 接口文档: http://%LANIP%:8080/swagger-ui.html
echo 接口文档(本机): http://localhost:8080/swagger-ui.html
echo 停止服务: 双击 stop.bat
ping -n 6 127.0.0.1 >nul
exit /b 0

:overtime
echo [超时] 服务未在 90 秒内就绪，请查看两个黑窗口里的日志
exit /b 1
