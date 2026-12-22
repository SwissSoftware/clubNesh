# Production image of the backend (task 10.1). Build context: backend/
# Maven comes with the image instead of through mvnw. Keep the version in line with .mvn/wrapper/maven-wrapper.properties.
FROM maven:3.10.0-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml ./
# Maven Central answers shared runners with 429 at times; finished downloads are kept between attempts.
RUN for wait in 15 45 90 0; do \
		mvn -B -ntp dependency:go-offline && exit 0; \
		[ "$wait" = 0 ] || { echo "Maven failed, next attempt in ${wait}s" >&2; sleep "$wait"; }; \
	done; exit 1
COPY src src
RUN mvn -B -ntp package -DskipTests && cp target/*.jar /app.jar

# Not the Alpine variant: the invoice PDFs use java.awt, which needs fontconfig. curl is for the health check.
FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
	&& groupadd --system clubnesh && useradd --system --gid clubnesh clubnesh \
	&& mkdir -p /data/exports && chown -R clubnesh:clubnesh /data
COPY --from=build /app.jar /app/app.jar
USER clubnesh
ENV CLUBNESH_PORT=8090 CLUBNESH_EXPORT_DIR=/data/exports TZ=Europe/Zurich
EXPOSE 8090
# There is no health endpoint; any HTTP answer (401 without a session) means the backend is up.
HEALTHCHECK --interval=10s --timeout=3s --start-period=90s --retries=5 \
	CMD curl -s -o /dev/null http://127.0.0.1:8090/api/me || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+UseCompactObjectHeaders", "-Djava.awt.headless=true", "-jar", "/app/app.jar"]
