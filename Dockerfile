FROM eclipse-temurin:26-jdk-alpine AS build
WORKDIR /workspace
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY hub-core hub-core
COPY hub-hubject hub-hubject
COPY hub-gireve hub-gireve
COPY hub-echx hub-echx
RUN ./gradlew assemble --no-daemon

FROM eclipse-temurin:26-jre-alpine
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=build /workspace/hub-core/build/libs/*.jar /app/libs/
COPY --from=build /workspace/hub-hubject/build/libs/*.jar /app/libs/
COPY --from=build /workspace/hub-gireve/build/libs/*.jar /app/libs/
COPY --from=build /workspace/hub-echx/build/libs/*.jar /app/libs/
USER app
ENTRYPOINT ["java", "-version"]
