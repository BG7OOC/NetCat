@echo off
cd /d "%~dp0"
setlocal
call find-jdk.bat || goto fail
call build.bat auto || exit /b 1
if exist dist\NetCat (
 move "dist\NetCat" "dist\NetCat-old-%RANDOM%-%RANDOM%" || goto fail
)
if exist stage move "stage" "stage-old-%RANDOM%-%RANDOM%" || goto fail
mkdir stage || goto fail
copy /Y app\NetCat.jar stage\ || goto fail
copy /Y lib\*.jar stage\ || goto fail
copy /Y ipv6-demo.pcapng stage\ || goto fail
copy /Y http-demo.pcap stage\ || goto fail
copy /Y demo.pcapng stage\ || goto fail
copy /Y LICENSE-OpenJFX.txt stage\ || goto fail
copy /Y LICENSE-JNA.txt stage\ || goto fail
jpackage --app-version 2.3.0 --java-options "--enable-native-access=ALL-UNNAMED" --type app-image --name NetCat --input stage --dest dist --main-jar NetCat.jar --main-class Launcher --add-modules java.se,jdk.unsupported,jdk.unsupported.desktop,jdk.charsets,jdk.localedata || goto fail
echo Ready: dist\NetCat\NetCat.exe
if /I not "%~1"=="auto" pause
exit /b 0
:fail
if /I not "%~1"=="auto" pause
exit /b 1
