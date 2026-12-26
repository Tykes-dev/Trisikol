@echo off
title TrisiKol - Frontend + Backend
echo Starting TrisiKol frontend and backend together.
echo You do not need to open either service separately.
echo Keep this window open while using the local preview.
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-preview.ps1" %*
if errorlevel 1 (
  echo.
  echo TrisiKol could not start. Read the error above.
  pause
)
