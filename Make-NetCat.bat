@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0" || goto fail
if not exist "NetCat.iss" (
 echo Put this BAT next to NetCat.iss in the extracted NetCat folder.
 goto fail
)
set "NC_TOOL="
if not "%~1"=="" call :select "%~f1"
for %%T in (ISCC.exe ISIDE.exe) do (
 if not defined NC_TOOL if not "%%~$PATH:T"=="" set "NC_TOOL=%%~$PATH:T"
 for %%D in ("%ProgramFiles(x86)%" "%ProgramFiles%" "%LocalAppData%\Programs") do for %%V in (6 7) do if not defined NC_TOOL if exist "%%~D\Inno Setup %%V\%%T" set "NC_TOOL=%%~D\Inno Setup %%V\%%T"
)
if not defined NC_TOOL (
 echo Select ISIDE.exe or ISCC.exe in the Inno Setup folder.
 for /f "usebackq delims=" %%F in (`powershell.exe -NoProfile -STA -Command "Add-Type -AssemblyName System.Windows.Forms; $f=New-Object System.Windows.Forms.OpenFileDialog; $f.Title='Select ISIDE.exe or ISCC.exe'; $f.Filter='Inno Setup compiler|ISIDE.exe;ISCC.exe'; if($f.ShowDialog() -eq 'OK') {Write-Output $f.FileName}"`) do call :select "%%F"
)
if not defined NC_TOOL (
 echo Drag ISIDE.exe or ISCC.exe onto this BAT to try again.
 goto fail
)
echo Compiler: "%NC_TOOL%"
for %%F in ("%NC_TOOL%") do set "NC_NAME=%%~nxF"
if /i "%NC_NAME%"=="ISIDE.exe" (
 "%NC_TOOL%" -cc "%CD%\NetCat.iss"
) else (
 "%NC_TOOL%" "%CD%\NetCat.iss"
)
if errorlevel 1 goto fail
if not exist "output\*.exe" goto fail
start "" "%CD%\output"
exit /b 0
:select
if not exist "%~f1" exit /b 0
if /i "%~nx1"=="ISIDE.exe" set "NC_TOOL=%~f1"
if /i "%~nx1"=="ISCC.exe" set "NC_TOOL=%~f1"
exit /b 0
:fail
echo Build did not complete. Check the compiler message and NetCat-build.log if available.
pause
exit /b 1
