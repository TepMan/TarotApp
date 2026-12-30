# syntax=docker/dockerfile:1

FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /workspace

COPY backend/pom.xml backend/pom.xml
COPY backend/src backend/src
RUN mvn -f backend/pom.xml -q -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /app

COPY --from=build /workspace/backend/target/*.jar /app/app.jar
# Kartenbilder (CC BY-NC) werden nicht ins Image gebacken, sondern per Volume nach /app/static/card_images/720px gemountet.

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

