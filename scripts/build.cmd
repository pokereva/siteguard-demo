@echo off
rem 编译后端（Windows cmd 版）
setlocal
cd /d "%~dp0.."
if not exist build\classes mkdir build\classes
dir /s /b backend\src\main\java\*.java > build\sources.txt
javac -encoding UTF-8 -source 21 -target 21 -cp "lib\gson.jar;lib\jsoup.jar" -d build\classes @build\sources.txt
if errorlevel 1 exit /b 1
echo 编译完成 -^> build\classes
