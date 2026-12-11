#!/usr/bin/env bash
# 运行单元测试（JUnit 5，使用 lib/junit.jar 的 console launcher）。
set -euo pipefail
cd "$(dirname "$0")/.."

TEST_SRC="backend/src/test/java"
TEST_OUT="build/test-classes"
MAIN_CP="build/classes;lib/gson.jar;lib/jsoup.jar"

bash scripts/build.sh
mkdir -p "$TEST_OUT"
find "$TEST_SRC" -name '*.java' > build/test-sources.txt
echo "测试文件：$(wc -l < build/test-sources.txt)"

javac -encoding UTF-8 -source 21 -target 21 -cp "$MAIN_CP;lib/junit.jar" -d "$TEST_OUT" @build/test-sources.txt
java -jar lib/junit.jar execute \
  --class-path "$MAIN_CP;$TEST_OUT" \
  --scan-class-path "$TEST_OUT" \
  --details=tree \
  --disable-banner
