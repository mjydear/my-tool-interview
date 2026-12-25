FROM docker.io/library/eclipse-temurin:21-jre
WORKDIR /app
COPY backend/target/interview-assistant-backend-0.1.0.jar /app/app.jar
ENV APP_DEMO_MODE=true
ENV SERVER_PORT=10000
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65.0 -XX:+UseSerialGC"
EXPOSE 10000
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
