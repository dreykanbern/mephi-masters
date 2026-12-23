FROM maven:3.9.12-eclipse-temurin-17-alpine AS build
WORKDIR /build
COPY pom.xml .
COPY src/ src/
RUN --mount=type=cache,id=mephi-jar-check-maven,target=/root/.m2/repository \
    mvn -B -ntp verify

FROM eclipse-temurin:17-jre-alpine AS runtime
WORKDIR /app
COPY --from=build /build/target/jar-check.jar /app/jar-check.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/jar-check.jar"]
CMD ["/app/jar-check.jar"]
