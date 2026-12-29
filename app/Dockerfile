# syntax=docker/dockerfile:1.7

# ---- Stage 1: build -------------------------------------------------------
# Used when building the image directly (docker build). The Jenkins pipeline instead builds and
# tests the jar first and uses Dockerfile.ci, so tests are not run twice.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q dependency:go-offline
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -q package -DskipTests

# ---- Stage 2: split the fat jar into layers so rebuilds only re-push what changed ----
FROM eclipse-temurin:21-jre-noble AS layers
WORKDIR /layers
COPY --from=build /workspace/target/repo-pulse-*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --destination extracted

# ---- Stage 3: runtime -----------------------------------------------------
# Pinned to Ubuntu 24.04 LTS ("noble"); see Dockerfile.ci for why the floating tag is avoided.
FROM eclipse-temurin:21-jre-noble
ARG GIT_COMMIT=unknown
ARG BUILD_DATE=unknown
LABEL org.opencontainers.image.title="repo-pulse" \
      org.opencontainers.image.source="https://github.com/mariusforreal/cicd-eks-pipeline" \
      org.opencontainers.image.revision="${GIT_COMMIT}" \
      org.opencontainers.image.created="${BUILD_DATE}"

# Pull in the distribution's security fixes that landed after the base image was built.
RUN apt-get update \
 && apt-get -y --no-install-recommends upgrade \
 && rm -rf /var/lib/apt/lists/*

# Non-root user with a fixed numeric UID, so Kubernetes can verify runAsNonRoot.
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
WORKDIR /app

COPY --from=layers --chown=app:app /layers/extracted/dependencies/ ./
COPY --from=layers --chown=app:app /layers/extracted/spring-boot-loader/ ./
COPY --from=layers --chown=app:app /layers/extracted/snapshot-dependencies/ ./
COPY --from=layers --chown=app:app /layers/extracted/application/ ./

ENV GIT_COMMIT=${GIT_COMMIT} \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

USER 10001:10001
EXPOSE 8080

# No HEALTHCHECK on purpose: Kubernetes drives liveness and readiness through /actuator/health/*.
ENTRYPOINT ["java", "-jar", "app.jar"]
