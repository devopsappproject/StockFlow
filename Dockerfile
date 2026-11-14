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
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
