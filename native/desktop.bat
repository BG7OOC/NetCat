@echo off
setlocal
cd /d "%~dp0.."
if not defined GRAALVM_HOME set "GRAALVM_HOME=%JAVA_HOME%"
set "JAVA_HOME=%GRAALVM_HOME%"
set "PATH=%JAVA_HOME%\bin;%PATH%"
call mvn -B -Pnative -DskipTests package gluonfx:build || exit /b 1
