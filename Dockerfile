# API image only. Frontend remains on Vercel; no credentials enter build stages.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY trisikol-backend/pom.xml ./pom.xml
COPY trisikol-backend/src/main ./src/main
RUN mvn -B -Pproduction-package -DskipTests package

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
RUN groupadd --gid 10001 trisikol && useradd --uid 10001 --gid trisikol --no-create-home trisikol
COPY --from=build --chown=10001:10001 /build/target/trisikol-api.jar /app/app.jar
COPY --chown=10001:10001 deployment/start-api.sh /app/start-api.sh
RUN chmod 500 /app/start-api.sh
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["/bin/sh", "/app/start-api.sh"]
