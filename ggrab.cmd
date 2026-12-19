@echo off
setlocal
if not exist "%~dp0target\ggrab.jar" (
    echo Run setup.cmd first.
    if "%~1"=="" pause
    exit /b 1
)
set "JAVABIN="
if exist "%ProgramFiles%\Java\jdk-21\bin\java.exe" set "JAVABIN=%ProgramFiles%\Java\jdk-21\bin\"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVABIN=%JAVA_HOME%\bin\"
if "%~1"=="" goto gui
"%JAVABIN%java.exe" -jar "%~dp0target\ggrab.jar" %*
exit /b %errorlevel%

:gui
cd /d "%~dp0"
start "ggrab" "%JAVABIN%javaw.exe" -jar "target\ggrab.jar"
