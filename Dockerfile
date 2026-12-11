# 部署镜像：JDK 21 + 预编译 jar 依赖，无 Maven/Gradle
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY lib ./lib
COPY backend ./backend
RUN mkdir -p build/classes \
    && find backend/src/main/java -name '*.java' > build/sources.txt \
    && javac -encoding UTF-8 --release 21 -cp "lib/gson.jar:lib/jsoup.jar" -d build/classes @build/sources.txt

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/build/classes ./build/classes
COPY --from=build /src/lib ./lib
COPY web ./web
COPY config ./config
# 云平台（Render 等）会注入 PORT；容器内默认监听全部网卡
ENV SERVER_HOST=0.0.0.0
ENV SERVER_PORT=8080
EXPOSE 8080
ENTRYPOINT ["java", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", \
            "-cp", "build/classes:lib/gson.jar:lib/jsoup.jar", \
            "com.example.siteguard.App"]
