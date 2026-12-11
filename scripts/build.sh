#!/usr/bin/env bash
# 编译后端（零依赖构建：只依赖 lib/ 下随仓库携带的三个 jar）。
set -euo pipefail
cd "$(dirname "$0")/.."

SRC="backend/src/main/java"
OUT="build/classes"
LIB_CP="lib/gson.jar;lib/jsoup.jar"

mkdir -p "$OUT" build
find "$SRC" -name '*.java' > build/sources.txt
echo "待编译文件：$(wc -l < build/sources.txt)"

javac -encoding UTF-8 -source 21 -target 21 -cp "$LIB_CP" -d "$OUT" @build/sources.txt
echo "编译完成 -> $OUT"
