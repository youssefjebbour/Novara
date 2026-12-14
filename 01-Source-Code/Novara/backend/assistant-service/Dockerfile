FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY . .
RUN mvn -B -pl assistant-service -am package -DskipTests
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S novara && adduser -S novara -G novara && mkdir /app/uploads && chown novara:novara /app/uploads
COPY --from=build /build/assistant-service/target/*.jar /app/application.jar
USER novara
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:ActiveProcessorCount=2"
ENTRYPOINT ["java","-jar","/app/application.jar"]
