@echo off
set "NC_JDK="
for /f "tokens=1,* delims==" %%A in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /C:"java.home ="') do for /f "tokens=* delims= " %%C in ("%%B") do call :check "%%C"
if defined JAVA_HOME call :check "%JAVA_HOME%"
if not defined NC_JDK for /d %%D in ("%ProgramW6432%\Java\jdk*" "%ProgramW6432%\Microsoft\jdk*" "%ProgramW6432%\Eclipse Adoptium\jdk*" "%ProgramFiles%\Java\jdk*" "%ProgramFiles%\Microsoft\jdk*" "%ProgramFiles%\Eclipse Adoptium\jdk*") do call :check "%%~fD"
if not defined NC_JDK (
 echo Full x64 JDK 21+ required. Check JAVA_HOME.
 exit /b 1
)
set "JAVA_HOME=%NC_JDK%"
set "PATH=%NC_JDK%\bin;%PATH%"
echo Using %NC_JDK%
exit /b 0
:check
if defined NC_JDK exit /b 0
for %%T in (java javac jar jpackage jlink) do if not exist "%~1\bin\%%T.exe" exit /b 0
for /f "usebackq tokens=1,2 delims==" %%A in ("%~1\release") do if "%%A"=="JAVA_VERSION" for /f "tokens=1 delims=.-+" %%V in ("%%~B") do if %%V GEQ 21 set "NC_JDK=%~1"
exit /b 0
