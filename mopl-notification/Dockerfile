# 1. 빌드 스테이지
FROM eclipse-temurin:21-jdk AS builder

WORKDIR /app

# Gradle 래퍼 및 빌드 설정 파일 복사
COPY gradlew .
COPY gradle gradle
COPY build.gradle settings.gradle ./
COPY mopl-batch/build.gradle mopl-batch/
COPY mopl-content/build.gradle mopl-content/
COPY mopl-dm/build.gradle mopl-dm/
COPY mopl-gateway/build.gradle mopl-gateway/
COPY mopl-image/build.gradle mopl-image/
COPY mopl-notification/build.gradle mopl-notification/
COPY mopl-playlist/build.gradle mopl-playlist/
COPY mopl-user/build.gradle mopl-user/
COPY mopl-live-chat/build.gradle mopl-live-chat/
COPY mopl-proto/build.gradle mopl-proto/
COPY mopl-security/build.gradle mopl-security/

# 의존성 다운로드 캐싱
RUN chmod +x ./gradlew && ./gradlew :mopl-notification:dependencies --no-daemon

# 소스 코드 복사 및 애플리케이션 빌드
COPY mopl-proto/src mopl-proto/src
COPY mopl-security/src mopl-security/src
COPY mopl-notification/src mopl-notification/src
RUN ./gradlew :mopl-notification:bootJar -x test --no-daemon

# 2. 실행 스테이지
FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

COPY --from=builder /app/mopl-notification/build/libs/*.jar app.jar

EXPOSE 8086

ENTRYPOINT ["java", "-jar", "app.jar"]
