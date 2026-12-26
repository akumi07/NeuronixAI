FROM eclipse-temurin:21-jre

WORKDIR /app

COPY target/neuronix-backend-*.jar app.jar

# Not root, so a break-in can do less.
RUN useradd --system --no-create-home app
USER app

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
