FROM maven:3.9-eclipse-temurin-21 AS builder

WORKDIR /workspace

COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src src
RUN mvn -q package -DskipTests

FROM eclipse-temurin:21-jre

WORKDIR /app
# OpenTelemetry Java agent (copied by Maven): zero-code tracing, configured with OTEL_* env vars
COPY --from=builder /workspace/target/opentelemetry-javaagent.jar /app/opentelemetry-javaagent.jar
COPY --from=builder /workspace/target/feeds-*.jar app.jar
# the agent reads its otel.* settings from here (Spring reads its copy inside the jar)
COPY --from=builder /workspace/src/main/resources/application.properties /app/application.properties

EXPOSE 8080
ENTRYPOINT ["java", "-javaagent:/app/opentelemetry-javaagent.jar", "-Dotel.javaagent.configuration-file=/app/application.properties", "-jar", "app.jar"]
