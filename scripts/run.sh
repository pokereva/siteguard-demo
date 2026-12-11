#!/usr/bin/env bash
# 启动服务：先编译，再以 8080 端口运行（打开 http://127.0.0.1:8080）。
set -euo pipefail
cd "$(dirname "$0")/.."

bash scripts/build.sh

APP_CP="build/classes;lib/gson.jar;lib/jsoup.jar"
echo "启动 SiteGuard Demo …"
exec java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$APP_CP" com.example.siteguard.App
