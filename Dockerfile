# syntax=docker/dockerfile:1

# ---- build stage: Maven and a full JDK, never shipped ----
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# ---- runtime stage: only a Java runtime and the jar ----
FROM eclipse-temurin:21-jre-noble
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --home-dir /app --no-create-home --shell /usr/sbin/nologin app \
 && mkdir -p /app/data /app/logs \
 && chown -R app:app /app
WORKDIR /app
COPY --from=build --chown=app:app /build/target/*.jar /app/app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]