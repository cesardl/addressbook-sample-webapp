# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /app
COPY pom.xml .
COPY src src
# Las pruebas necesitan Docker (Testcontainers): ejecutar `mvn clean verify` antes de construir.
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package -Dmaven.test.skip=true

FROM eclipse-temurin:21-jre-alpine
COPY --from=build /app/target/address-book.jar /app.jar
# Ganan sobre application.yml. host.docker.internal es la computadora que ejecuta Docker Desktop.
# La contraseña no está en la imagen: pasar DB_PASSWORD con `docker run --env-file .env`.
ENV TZ=America/Lima \
    SERVER_ADDRESS=0.0.0.0 \
    SERVER_PORT=8080 \
    SPRING_DATASOURCE_URL="jdbc:mysql://host.docker.internal:3314/address_book?sslMode=REQUIRED&serverTimezone=America/Lima"
EXPOSE 8080
USER nobody
ENTRYPOINT ["java", "-jar", "/app.jar"]
