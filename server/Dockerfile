# The one server image, for every host. Build context is the `server` module, so the fat jar
# must already exist at server/build/libs/*-all.jar before this is built.
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app
COPY build/libs/*-all.jar /app/server.jar

# No JVM flags are set here. The JVM sizes itself from the memory the container is given,
# and a host that needs explicit limits sets them in the JAVA_TOOL_OPTIONS variable.
ENTRYPOINT ["java", "-Dlogback.configurationFile=logback.xml", "-jar", "/app/server.jar"]
