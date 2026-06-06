FROM eclipse-temurin:17-jre-jammy

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends docker.io ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY target/gis-platform-1.0.0.jar /app/gis-platform.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/gis-platform.jar"]
