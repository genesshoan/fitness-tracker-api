# syntax=docker/dockerfile:1
FROM eclipse-temurin:25-jdk-alpine-3.24 AS build
WORKDIR /source
# Resolve the dependencies first: a change in the sources does not invalidate this layer.
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon --console=plain dependencies --configuration runtimeClasspath || true
COPY src/ src/
# The AOT processing resolves the placeholders of the configuration, the mail host included.
ENV MAIL_HOST=localhost
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar -x test \
    && jlink --add-modules java.base,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.crypto.ec,jdk.net,jdk.unsupported \
        --strip-debug --no-header-files --no-man-pages --compress=2 --output /opt/jre

# The runtime only needs the modules the application uses, not the whole JDK.
FROM alpine:3.22
ARG APP_VERSION=0.0.1-SNAPSHOT
RUN apk add --no-cache vips-tools \
    && addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build --chown=app:app /opt/jre /opt/jre
COPY --from=build --chown=app:app /source/build/libs/*.jar app.jar
LABEL version="${APP_VERSION}"
EXPOSE 8080
USER app
ENTRYPOINT ["/opt/jre/bin/java", "-XX:MaxRAMPercentage=75.0", "-XX:+UseSerialGC", "-Xss512k", "-XX:MaxMetaspaceSize=160m", "-jar", "/app/app.jar"]
