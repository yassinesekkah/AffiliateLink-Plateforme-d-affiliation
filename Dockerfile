FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src

RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre AS runtime

WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

RUN groupadd --system appgroup && \
    useradd --system --gid appgroup appuser

RUN mkdir -p /app/logs && \
    chown appuser:appgroup /app/logs

USER appuser

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
