# Build stage
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests

# Runtime stage
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/target/groundtruth.jar /app/groundtruth.jar

# Mount or copy the workspace (datasets/, runs/) at /data; the server reads it
# through groundtruth.root.
ENV GROUNDTRUTH_ROOT=/data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/groundtruth.jar"]
CMD []
