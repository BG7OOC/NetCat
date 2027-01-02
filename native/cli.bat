@echo off
setlocal
cd /d "%~dp0.."
if defined GRAALVM_HOME set "PATH=%GRAALVM_HOME%\bin;%PATH%"
if not exist target\core mkdir target\core
javac -encoding UTF-8 -d target\core -sourcepath src\main\java src\main\java\NetCatCLI.java || exit /b 1
call native-image -Ob --no-fallback -cp target\core -o target\NetCatCLI NetCatCLI || exit /b 1
target\NetCatCLI.exe --echo || exit /b 1
