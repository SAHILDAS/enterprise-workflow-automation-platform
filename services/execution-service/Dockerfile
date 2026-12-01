# syntax=docker/dockerfile:1.7
# Build from the repository root:  docker build -f services/execution-service/Dockerfile .
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /build

# Poms first so the dependency download layer is cached until a pom changes.
COPY .mvn .mvn
COPY pom.xml .
COPY libs/workflow-contracts/pom.xml libs/workflow-contracts/
COPY libs/platform-common/pom.xml libs/platform-common/
COPY services/workflow-service/pom.xml services/workflow-service/
COPY services/execution-service/pom.xml services/execution-service/
COPY libs libs
COPY services services

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl services/execution-service -am -DskipTests package \
 && java -Djarmode=tools -jar services/execution-service/target/execution-service-*.jar extract --layers --launcher --destination /extracted

FROM eclipse-temurin:21-jre-noble
LABEL org.opencontainers.image.title="execution-service" \
      org.opencontainers.image.source="https://github.com/SAHILDAS/enterprise-workflow-automation-platform" \
      org.opencontainers.image.licenses="MIT"

RUN groupadd --system spring && useradd --system --gid spring --no-create-home spring
WORKDIR /app

# Least-frequently-changing layers first.
COPY --from=build /extracted/dependencies/ ./
COPY --from=build /extracted/spring-boot-loader/ ./
COPY --from=build /extracted/snapshot-dependencies/ ./
COPY --from=build /extracted/application/ ./

USER spring
EXPOSE 8082

ENV SERVER_PORT=8082 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+ExitOnOutOfMemoryError"

HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/${SERVER_PORT} && printf "GET /actuator/health/readiness HTTP/1.0\r\n\r\n" >&3 && grep -q "\"UP\"" <&3'

# exec so the JVM is PID 1 and receives SIGTERM for a graceful shutdown.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher"]
