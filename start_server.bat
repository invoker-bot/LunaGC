@echo off
rem ---------------------------------------------------------------------------
rem  Double-click launcher for the default LunaGC Compose runtime.
rem  Requires Task and Docker Compose. See compose.yaml for the protocol default.
rem ---------------------------------------------------------------------------
cd /d "%~dp0"

call task serve
echo.
echo ------------------------------------------------------------------
echo The Compose services run in the background. Logs: task serve:logs
echo Status: task serve:status    Stop: task serve:stop
echo ------------------------------------------------------------------
pause
