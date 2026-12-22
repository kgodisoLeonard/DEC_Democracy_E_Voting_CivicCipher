FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN groupadd --system --gid 10001 civiccipher && useradd --system --uid 10001 --gid 10001 civiccipher
COPY --from=build /build/target/dec-api.jar /app/dec-api.jar
USER 10001:10001
ENV STORAGE=postgresql BIND=0.0.0.0 PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080; printf "GET /health HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n" >&3; head -n 1 <&3 | grep -q "200 OK"'
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","/app/dec-api.jar"]
