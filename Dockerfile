
FROM public.ecr.aws/awsguru/aws-lambda-adapter:0.9.1 AS adapter

FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=adapter /lambda-adapter /opt/extensions/lambda-adapter

COPY target/*.jar app.jar

ENV PORT=8080
ENV SERVER_PORT=8080

EXPOSE 8080

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
