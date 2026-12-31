@echo off
setlocal
set "NC_ISCC="
if /I "%~nx1"=="ISCC.exe" if exist "%~f1" set "NC_ISCC=%~dp1"
if not defined NC_ISCC for %%D in ("%ProgramFiles(x86)%\Inno Setup 6" "%ProgramFiles%\Inno Setup 6" "%LOCALAPPDATA%\Programs\Inno Setup 6" "%ProgramFiles%\Inno Setup 7" "%LOCALAPPDATA%\Programs\Inno Setup 7") do if exist "%%~D\ISCC.exe" set "NC_ISCC=%%~D"
if not defined NC_ISCC (
 echo Cannot find ISCC.exe. Drag ISCC.exe onto this BAT and retry.
 pause
 exit /b 1
)
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; $d=$env:NC_ISCC.TrimEnd([char]92); if($d.Contains(';')){throw 'Invalid directory'}; $k=[Microsoft.Win32.Registry]::CurrentUser.CreateSubKey('Environment'); try{$old=[string]$k.GetValue('Path','',[Microsoft.Win32.RegistryValueOptions]::DoNotExpandEnvironmentNames); $entries=($old+';'+$env:Path).Split(';') | ForEach-Object {[Environment]::ExpandEnvironmentVariables($_.Trim().Trim([char]34)).TrimEnd([char]92)}; if($entries -contains $d){Write-Host 'Already configured.'}else{$new=if($old){$old+';'+$d}else{$d}; if($new.Length -ge 32767){throw 'PATH too long'}; $kind=if($k.GetValueNames() -contains 'Path'){$k.GetValueKind('Path')}else{[Microsoft.Win32.RegistryValueKind]::ExpandString}; $k.SetValue('Path',$new,$kind); Write-Host 'Added to user PATH:' $d}}finally{$k.Close()}"
if errorlevel 1 (
 pause
 exit /b 1
)
set "PATH=%PATH%;%NC_ISCC%"
where.exe ISCC.exe
echo Sign out and back in if a new terminal does not see the change.
pause
