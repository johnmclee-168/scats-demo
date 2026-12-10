# Shared image for every Java service (simulator, status-processor, bridge, site-api, insights-api).
# Multi-stage: stage 1 extracts the Spring Boot layers from the boot jar built by Gradle
# (`./gradlew :<module>:bootJar`), stage 2 is a small JRE image running as a non-root user.
# The same image runs locally, on the region gateway EC2 and on ECS Fargate.
#
# The build context is the module's build/libs folder, so only its own boot jar is sent:
# Build: docker build -f docker/java-service.Dockerfile --build-arg MODULE=site-api -t scats-demo/site-api site-api/build/libs

FROM eclipse-temurin:21-jre AS extract
ARG MODULE
WORKDIR /work
COPY app.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:21-jre
ARG MODULE
LABEL org.opencontainers.image.title="scats-demo-${MODULE}" \
      org.opencontainers.image.description="John Lee SCATS Demo - ${MODULE} (personal learning project, synthetic data)"
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && rm -rf /var/lib/apt/lists/* \
 && useradd --system --uid 10001 --home /app app
WORKDIR /app
COPY --from=extract /work/extracted/dependencies/ ./
COPY --from=extract /work/extracted/spring-boot-loader/ ./
COPY --from=extract /work/extracted/snapshot-dependencies/ ./
COPY --from=extract /work/extracted/application/ ./
USER 10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
  CMD curl -fsS "http://localhost:${SERVER_PORT:-8080}/actuator/health/readiness" || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
