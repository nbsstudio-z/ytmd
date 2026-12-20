@echo off
setlocal
if "%~1"=="" goto usage
if not exist "%~1\runtime\python.exe" goto usage
"%~1\runtime\python.exe" -B -X utf8 "%~dp0..\tests\windows_smoke.py" "%~1\runtime"
exit /b %errorlevel%
:usage
echo Usage: check_windows.cmd "C:\path\to\extracted\YTMD"
exit /b 1
