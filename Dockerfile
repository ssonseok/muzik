# 1단계: 빌드 (JDK + Gradle)
FROM eclipse-temurin:17-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null 2>&1 || true
COPY src src
RUN ./gradlew --no-daemon bootJar -x test

# 2단계: 실행 (JRE 만 - 이미지가 작다)
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --no-create-home appuser
COPY --from=build /workspace/build/libs/*-SNAPSHOT.jar app.jar
USER appuser
ENV TZ=Asia/Seoul SPRING_PROFILES_ACTIVE=prod JAVA_OPTS="-Xms256m -Xmx768m"
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
