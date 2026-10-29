# ============================================================
# Server Dockerfile — Network Programming Assignment
# ============================================================
# Replace this template with your actual build instructions.
# Examples for common languages are in GETTING_STARTED.md
# ============================================================

FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/network-programming-server-1.0.0-SNAPSHOT.jar app.jar
EXPOSE 5000 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
