# Multi-stage build for ShipLens: Angular UI + Spring Boot API in one image.
#
#   docker build -t shiplens .
#   docker run -p 8080:8080 \
#     -e SHIPLENS_DB_URL=jdbc:postgresql://host.docker.internal:5432/shiplens \
#     -e SHIPLENS_DB_USER=shiplens -e SHIPLENS_DB_PASSWORD=... \
#     -e SHIPLENS_ALLOWED_HOSTS=localhost shiplens

# Stage 1 — build the Angular UI into frontend/dist/frontend/browser.
FROM node:22-alpine AS frontend
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# Stage 2 — build the Spring Boot jar; processResources bundles the UI as static content.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY backend/ ./backend/
COPY --from=frontend /build/frontend/dist/frontend/browser ./frontend/dist/frontend/browser
WORKDIR /build/backend
RUN chmod +x gradlew && ./gradlew --no-daemon clean bootJar -x test

# Stage 3 — minimal, non-root Java 21 runtime.
FROM gcr.io/distroless/java21-debian12:nonroot
ENV SPRING_PROFILES_ACTIVE=prod
COPY --from=build /build/backend/build/libs/shiplens-backend-*-SNAPSHOT.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
