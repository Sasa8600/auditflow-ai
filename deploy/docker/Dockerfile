# Runtime image for one Spring Boot module. Build the jars first: ./mvnw -B package -DskipTests
#   docker build -f deploy/docker/Dockerfile --build-arg MODULE=api-service -t auditflow-api-service .
FROM eclipse-temurin:25-jre-alpine
ARG MODULE
# Numeric uid/gid so Kubernetes runAsNonRoot can verify it.
RUN addgroup -S -g 1000 app && adduser -S -u 1000 -G app app
WORKDIR /app
COPY ${MODULE}/target/${MODULE}-*.jar app.jar
USER 1000:1000
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
