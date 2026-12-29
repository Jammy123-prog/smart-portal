@echo off
rem Start the portal on Windows. Requires Docker Desktop (or Docker) running.
cd /d "%~dp0"
if not exist data\portal.mv.db (
  echo ERROR: data\portal.mv.db is missing. Restore it from your backup before starting.
  exit /b 1
)
if exist images-amd64.tar (
  docker load -i images-amd64.tar
) else (
  echo No prebuilt images found, building locally...
  call build.bat
)
docker compose up -d
if errorlevel 1 exit /b 1
echo.
echo Portal: http://localhost:8088   (port is set in .env)
echo Stop:   docker compose down     (data in .\data is kept)
pause
