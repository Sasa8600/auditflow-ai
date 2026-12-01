# Runtime image for one Spring Boot module. Build the jars first: ./mvnw -B package -DskipTests
#   docker build -f deploy/docker/Dockerfile --build-arg MODULE=api-service -t auditflow-api-service .
FROM eclipse-temurin:21-jre-alpine
ARG MODULE
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY ${MODULE}/target/${MODULE}-*.jar app.jar
USER app
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
