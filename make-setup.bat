@echo off
setlocal
cd /d "%~dp0"
set "ISCC="
for %%I in (ISCC.exe) do set "ISCC=%%~$PATH:I"
for %%I in ("%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe" "%ProgramFiles%\Inno Setup 6\ISCC.exe" "%LocalAppData%\Programs\Inno Setup 6\ISCC.exe") do if exist "%%~I" set "ISCC=%%~I"
if not defined ISCC (
 echo Install Inno Setup 6.5+ from https://jrsoftware.org/isdl.php
 goto fail
)
"%ISCC%" NetCat.iss || goto fail
echo Ready: output\NetCat-Setup-2.2.0-x64.exe
pause
exit /b 0
:fail
if exist NetCat-build.log type NetCat-build.log
echo Setup build failed. See the error above.
pause
exit /b 1
