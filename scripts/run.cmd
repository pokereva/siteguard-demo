@echo off
rem 启动服务（Windows cmd 版）：编译后运行，浏览器打开 http://127.0.0.1:8080
setlocal
cd /d "%~dp0.."
call scripts\build.cmd
if errorlevel 1 exit /b 1
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "build\classes;lib\gson.jar;lib\jsoup.jar" com.example.siteguard.App
