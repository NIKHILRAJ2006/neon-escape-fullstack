# NEON ESCAPE - production image (backend jar + static frontend).
# Build from the project root:  docker build -t neon-escape .
# Run via docker-compose.prod.yml (recommended) - see DEPLOYMENT.md.

# ---- Build stage ----
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
# Dependencies first, so this layer is cached unless pom.xml changes.
COPY backend/pom.xml backend/pom.xml
RUN mvn -f backend/pom.xml -q dependency:go-offline
COPY backend/src backend/src
RUN mvn -f backend/pom.xml -q -DskipTests package

# ---- Runtime stage ----
FROM eclipse-temurin:21-jre
WORKDIR /app/backend
RUN useradd --system --home /app neon && mkdir -p /app/frontend
COPY --from=build /build/backend/target/neon-escape-backend-1.0.0.jar /app/backend/app.jar
COPY frontend/ /app/frontend/
USER neon
EXPOSE 8080
# The JRE image has no curl/wget; use bash's /dev/tcp to probe /api/health.
HEALTHCHECK --interval=15s --timeout=5s --start-period=40s --retries=5 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080; printf "GET /api/health HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3; grep -q "\"status\":\"UP\"" <&3'
# Configuration comes from environment variables (see .env.production.example).
ENTRYPOINT ["java", "-jar", "/app/backend/app.jar"]
