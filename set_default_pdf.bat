@echo off
chcp 65001 >nul
title Set RIP_A as Default PDF App
set "EXE_PATH=%~dp0target\release\rip_a.exe"
if not exist "%EXE_PATH%" set "EXE_PATH=%~dp0rip_a.exe"
reg add "HKCU\Software\Classes\.pdf" /ve /d "RIP_A.PDF" /f >nul
reg add "HKCU\Software\Classes\RIP_A.PDF" /ve /d "RIP_A PDF Document" /f >nul
reg add "HKCU\Software\Classes\RIP_A.PDF\shell\open\command" /ve /d "\"%EXE_PATH%\" \"%%1\"" /f >nul
echo [OK] RIP_A is now registered to open .pdf files automatically!
pause
