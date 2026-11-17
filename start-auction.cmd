@echo off
setlocal
cd /d "%~dp0"

docker info >nul 2>&1
if errorlevel 1 goto docker_error

echo Building and starting backend, TCP server/client and frontend using configured MySQL...
docker compose up --build -d --wait --wait-timeout 180
if errorlevel 1 goto startup_error

set "AUCTION_WEB_PORT=5173"
for /f "tokens=2 delims=:" %%P in ('docker compose port client 80') do set "AUCTION_WEB_PORT=%%P"
echo Application ready: http://localhost:%AUCTION_WEB_PORT%
if /i "%~1"=="--no-browser" exit /b 0
start "" "http://localhost:%AUCTION_WEB_PORT%"
echo Containers continue running in Docker Desktop after this window closes.
pause
exit /b 0

:docker_error
echo Docker Desktop is not ready. Start Docker Desktop, then run this file again.
if /i not "%~1"=="--no-browser" pause
exit /b 1

:startup_error
echo Startup failed. Check the service status below.
docker compose ps -a
echo To view backend logs: docker compose logs --tail 80 server
if /i not "%~1"=="--no-browser" pause
exit /b 1
