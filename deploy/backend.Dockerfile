FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY Bluethink-Portal-Backend/pom.xml .
COPY Bluethink-Portal-Backend/src ./src
RUN mvn -B verify
FROM eclipse-temurin:21-jre-noble
ARG BLUETHINK_RELEASE_ID=unknown
LABEL org.opencontainers.image.revision="${BLUETHINK_RELEASE_ID}"
RUN apt-get update && apt-get upgrade -y && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
RUN groupadd --system portal && useradd --system --gid portal portal && mkdir -p /data && chown portal:portal /data
WORKDIR /app
COPY --from=build /app/target/*.jar /app/portal.jar
USER portal
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=5 CMD curl -fsS http://127.0.0.1:8080/api/health/ready || exit 1
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/portal.jar"]
