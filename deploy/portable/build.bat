@echo off
rem Build the two images from the prebuilt artifacts in this folder.
cd /d "%~dp0"
docker build -t smart-portal-backend:portable backend
if errorlevel 1 exit /b 1
docker build -t smart-portal-frontend:portable frontend
if errorlevel 1 exit /b 1
echo Images built.
