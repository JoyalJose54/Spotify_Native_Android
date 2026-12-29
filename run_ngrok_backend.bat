@echo off
title Spotify Ingestion Backend (Ngrok Permanent Tunnel)
echo ========================================================
echo   Starting Spotify Ingestion Backend (Permanent Tunnel)
echo ========================================================
echo.

cd /d "%~dp0cloud_functions"

echo [1/2] Starting Python Backend on http://127.0.0.1:8080...
rem The server needs the Python that has its packages, which may not be the first one Windows finds
set "PY=python"
if exist "C:\Python313\python.exe" set "PY=C:\Python313\python.exe"
start "Spotify Backend Server" cmd /k "%PY% main.py"

set NGROK_DOMAIN=your-subdomain.ngrok-free.dev
if exist "%~dp0ngrok_domain.txt" (
    set /p NGROK_DOMAIN=<"%~dp0ngrok_domain.txt"
) else (
    echo [NOTICE] ngrok_domain.txt not found. Using default domain: %NGROK_DOMAIN%
    echo Create ngrok_domain.txt to configure your custom tunnel domain.
)

echo.
echo [2/2] Launching Permanent Tunnel at https://%NGROK_DOMAIN% ...
echo ========================================================
echo   Permanent URL: https://%NGROK_DOMAIN%
echo   Leave this window open while using the app!
echo   (For silent background auto-start on boot, run: run_backend_silent.vbs)
echo ========================================================
echo.
ngrok http --url=%NGROK_DOMAIN% 8080
pause
