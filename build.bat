@echo off
setlocal
cd /d "%~dp0"
call find-jdk.bat || goto fail
if not exist classes mkdir classes
if not exist app mkdir app
javac --release 21 -encoding UTF-8 --module-path lib --add-modules javafx.controls,com.sun.jna -d classes src\main\java\*.java Test.java CaptureTest.java HttpTest.java InsightsTest.java IPv6Test.java OwnersTest.java WorkbenchTest.java || goto fail
java -ea -cp classes Test || goto fail
java -ea -cp "classes;lib/jna.jar" CaptureTest || goto fail
java -ea -cp classes HttpTest || goto fail
java -ea -cp classes InsightsTest || goto fail
java -ea -cp "classes;lib/jna.jar" IPv6Test || goto fail
java -ea -cp "classes;lib/jna.jar" OwnersTest || goto fail
java -ea -cp classes WorkbenchTest || goto fail
jar --create --file app\NetCat.jar --main-class Launcher -C classes . theme.css || goto fail
exit /b 0
:fail
if /I not "%~1"=="auto" pause
exit /b 1
