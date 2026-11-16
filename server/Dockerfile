FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build

COPY pom.xml ./pom.xml
COPY gateway/pom.xml ./gateway/pom.xml
COPY server/pom.xml ./server/pom.xml

COPY gateway/src ./gateway/src
COPY server/src ./server/src

RUN mvn -q -pl server -am -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /build/server/target/network-programming-server-1.0.0-SNAPSHOT.jar app.jar

EXPOSE 5000 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
