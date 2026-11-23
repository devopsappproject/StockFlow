# ---------- Etage 1 : compilation ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B clean package -DskipTests

# ---------- Etage 2 : execution ----------
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S stockflow && adduser -S stockflow -G stockflow
COPY --from=build /build/target/*.jar app.jar
USER stockflow

# La plateforme peut injecter PORT ; Spring Boot lit cette variable via
# server.port=${PORT:8080}. EXPOSE reste 8080 pour un docker run local simple.
EXPOSE 8080

# Sonde locale sur /login, identique au healthcheck de la recette.
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD wget -q -O /dev/null "http://127.0.0.1:${PORT:-8080}/login" || exit 1

# Plan gratuit : memoire limitee. Le tas est plafonne a ~256 Mo et le GC
# serial limite l'empreinte hors tas.
ENTRYPOINT ["java", "-Xms128m", "-Xmx256m", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]
