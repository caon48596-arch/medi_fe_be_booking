# =====================================================================
# Multi-stage Dockerfile cho eMedical Booking (Backend + Embedded Static)
# Tối ưu cho máy chủ AWS EC2 (bao gồm t2.micro / t3.micro 1GB RAM)
# =====================================================================

# Stage 1: Build Frontend Static Bundle
FROM node:20-alpine AS frontend-builder
WORKDIR /workspace/frontend

ARG VITE_API_URL=
ENV VITE_API_URL=${VITE_API_URL}

COPY frontend/package*.json ./
RUN npm ci || npm install
COPY frontend/ ./
RUN npm run build

# Stage 2: Build Spring Boot Fat JAR (Java 21)
FROM maven:3.9.9-eclipse-temurin-21-alpine AS backend-builder
WORKDIR /workspace

COPY pom.xml ./
RUN mvn dependency:go-offline -B

COPY src ./src
RUN rm -rf ./src/main/resources/static && mkdir -p ./src/main/resources/static
COPY --from=frontend-builder /workspace/frontend/dist ./src/main/resources/static

RUN mvn clean package -DskipTests -B

# Stage 3: Lightweight JRE 21 Runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

ENV TZ=UTC
ENV SERVER_ADDRESS=0.0.0.0
ENV SERVER_PORT=8080
ENV JAVA_OPTS="-Xms256m -Xmx512m"

COPY --from=backend-builder /workspace/target/booking-0.0.1-SNAPSHOT.jar /app/app.jar

EXPOSE 8080

HEALTHCHECK --interval=20s --timeout=5s --start-period=40s --retries=5 \
    CMD wget --no-verbose --tries=1 --spider http://127.0.0.1:${SERVER_PORT}/api/health || exit 1

ENTRYPOINT ["sh", "-c", "java ${JAVA_OPTS} -Duser.timezone=UTC -jar /app/app.jar"]
