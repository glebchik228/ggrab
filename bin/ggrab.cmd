@echo off
if "%~1"=="" goto help
"%~dp0..\ggrab.cmd" %*
:help
"%~dp0..\ggrab.cmd" --help
