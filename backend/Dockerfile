# Build the jar first: ./mvnw package   (jOOQ codegen needs Docker, so it runs outside this image)
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /app
COPY target/assethub-api-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Duser.timezone=Asia/Jakarta", "-jar", "app.jar"]
