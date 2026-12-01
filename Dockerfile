FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew
COPY src src
RUN --mount=type=cache,target=/root/.gradle ./gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -g 10001 freshproof && adduser -D -u 10001 -G freshproof freshproof \
    && mkdir -p /app/logs /app/build/reports && chown -R freshproof:freshproof /app
WORKDIR /app
COPY --from=build /workspace/build/libs/freshproof-0.1.0.jar /app/freshproof.jar
COPY docs/contracts /app/docs/contracts
USER freshproof
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/freshproof.jar"]
