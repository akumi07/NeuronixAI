# Builds the app itself, so Docker is all you need: docker build -t neuronix-backend .
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
# Its own step: Docker keeps the libraries until pom.xml changes.
RUN ./mvnw -B -ntp -q dependency:go-offline
COPY src src
RUN ./mvnw -B -ntp -q package -DskipTests && cp target/neuronix-backend-*.jar app.jar \
    && java -Djarmode=tools -jar app.jar extract --layers --destination layers

FROM eclipse-temurin:21-jre
WORKDIR /app
# Not root, so a break-in can do less.
RUN useradd --system --no-create-home app
# Libraries first. They rarely change, so updates of the app stay small.
COPY --from=build /build/layers/dependencies/ ./
COPY --from=build /build/layers/spring-boot-loader/ ./
COPY --from=build /build/layers/snapshot-dependencies/ ./
COPY --from=build /build/layers/application/ ./
# Starts the app once without a database and saves the loaded classes, so that every later start is faster.
RUN DB_URL=jdbc:postgresql://none/none DB_USERNAME=none DB_PASSWORD=none OPENAI_API_KEY=none AI_ORCHESTRATOR_ENABLED=true \
    JWT_SECRET=only-for-this-build-step-0123456789 INTERNAL_TOKEN=only-for-this-build-step-0123456789 \
    java -XX:ArchiveClassesAtExit=app.jsa -Dspring.context.exit=onRefresh -Dspring.flyway.enabled=false \
    -Dspring.jpa.hibernate.ddl-auto=none -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect -Dspring.data.jdbc.dialect=postgresql \
    -jar app.jar > /tmp/training.log 2>&1 || (cat /tmp/training.log && false); rm /tmp/training.log && test -f app.jsa
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:SharedArchiveFile=app.jsa", "-XX:MaxRAMPercentage=60", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
