@echo off
rem 运行单元测试（Windows cmd 版）
setlocal
cd /d "%~dp0.."
call scripts\build.cmd
if errorlevel 1 exit /b 1
if not exist build\test-classes mkdir build\test-classes
dir /s /b backend\src\test\java\*.java > build\test-sources.txt
javac -encoding UTF-8 -source 21 -target 21 -cp "build\classes;lib\gson.jar;lib\jsoup.jar;lib\junit.jar" -d build\test-classes @build\test-sources.txt
if errorlevel 1 exit /b 1
java -jar lib\junit.jar execute --class-path "build\classes;build\test-classes;lib\gson.jar;lib\jsoup.jar" --scan-class-path build\test-classes --disable-banner
