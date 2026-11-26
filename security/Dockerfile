FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY security/ ./
RUN curl -fsSL https://repo.maven.apache.org/maven2/org/scala-sbt/sbt-launch/1.10.7/sbt-launch-1.10.7.jar \
      -o /tmp/sbt-launch.jar \
    && java -jar /tmp/sbt-launch.jar assembly

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/target/scala-3.3.6/forge-security-assembly-0.1.0.jar /app/security.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/security.jar"]
