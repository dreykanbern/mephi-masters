FROM maven:3.9.12-eclipse-temurin-17-alpine AS build
WORKDIR /build
COPY pom.xml .
COPY src/main/ src/main/
RUN --mount=type=cache,id=mephi-jar-check-maven,target=/root/.m2/repository \
    mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:17-jre-alpine AS runtime
RUN apk upgrade --no-cache
WORKDIR /app
COPY --from=build /build/target/jar-check.jar /app/jar-check.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-Xmx96m", "-Dsun.net.httpserver.maxReqTime=15", "-Dsun.net.httpserver.maxRspTime=15", "-cp", "jar-check.jar", "ru.mephi.jarcheck.JarCheckServer"]
