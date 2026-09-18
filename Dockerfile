FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
COPY event-contracts/pom.xml event-contracts/pom.xml
COPY order-service/pom.xml order-service/pom.xml
COPY notification-service/pom.xml notification-service/pom.xml
COPY event-contracts/src event-contracts/src
COPY order-service/src order-service/src
COPY notification-service/src notification-service/src
ARG SERVICE
RUN mvn -B -pl ${SERVICE} -am package -DskipTests
RUN cp ${SERVICE}/target/${SERVICE}-1.0.0-SNAPSHOT.jar /app.jar

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /app.jar app.jar
USER app
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
