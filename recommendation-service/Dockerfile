# syntax=docker/dockerfile:1.7

# Stage 1: Multi-module Maven build
FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
COPY common-library/pom.xml common-library/pom.xml
COPY discovery-server/pom.xml discovery-server/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY auth-service/pom.xml auth-service/pom.xml
COPY nutrition-service/pom.xml nutrition-service/pom.xml
COPY meal-service/pom.xml meal-service/pom.xml
COPY recommendation-service/pom.xml recommendation-service/pom.xml

COPY common-library/src common-library/src
COPY recommendation-service/src recommendation-service/src

RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -pl recommendation-service -am package -Dmaven.test.skip=true

# Stage 2: Minimal non-root JRE runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S appgroup && adduser -S appuser -G appgroup

COPY --from=builder --chown=appuser:appgroup /build/recommendation-service/target/recommendation-service-*.jar /app/app.jar

USER appuser
EXPOSE 8084

ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
