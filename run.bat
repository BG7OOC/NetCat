@echo off
cd /d "%~dp0"
java --module-path lib --add-modules javafx.controls,com.sun.jna -jar app\NetCat.jar
if errorlevel 1 pause
