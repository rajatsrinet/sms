# Runtime image. The jar is built by the pipeline (mvn verify) and copied in.
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 sms
WORKDIR /app
COPY target/student-service-*.jar app.jar
USER 10001
# 8080 inside the container; the Helm chart exposes it as a ClusterIP service
ENV SERVER_PORT=8080
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
