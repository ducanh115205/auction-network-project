# syntax=docker/dockerfile:1
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY gateway/pom.xml ./gateway/pom.xml
COPY server/pom.xml ./server/pom.xml
COPY gateway/src ./gateway/src
COPY server/src ./server/src
# Build the reactor so gateway is resolved locally, without a pre-populated host Maven cache.
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp -pl server -am -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN groupadd --system auction && useradd --system --gid auction auction
COPY --from=build --chown=auction:auction /build/server/target/network-programming-server-1.0.0-SNAPSHOT.jar app.jar
USER auction
EXPOSE 5000 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
