@echo off
setlocal
cd /d "%~dp0"
if not defined JAVA_HOME if exist "%ProgramFiles%\Java\jdk-21\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Java\jdk-21"
where ffmpeg.exe >nul || goto :failed
where ffprobe.exe >nul || goto :failed
if not exist ".venv\Scripts\python.exe" (
    python -m venv .venv || goto :failed
)
".venv\Scripts\python.exe" -m pip install --upgrade pip || goto :failed
".venv\Scripts\python.exe" -m pip install --upgrade "yt-dlp[default]" "spotdl>=4.5,<5" "gallery-dl>=1.28,<2" || goto :failed
where deno.exe >nul 2>nul
if errorlevel 1 (
    call npm install --prefix .venv --no-save --ignore-scripts --no-audit --no-fund @deno/win32-x64@2 || goto :failed
)
call mvn package || goto :failed
echo Ready. Launch ggrab.cmd
exit /b 0

:failed
echo Setup failed. Check the message above and the requirements in README.md.
pause
exit /b 1
