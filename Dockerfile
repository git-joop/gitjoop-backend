# 깃줍 앱 이미지 (BE-036, gitjoop-docs design/01-backend-setup.md §11.2)
# 운영·개발 compose(deploy/compose.*.yaml)가 이 파일로 이미지를 만든다. 테스트는 PR에서 이미 통과했으므로 건너뛴다.

# ── 빌드 ──────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
# BuildKit 없이(옛 빌더)도 되게 캐시 마운트는 쓰지 않는다. 대신 Gradle 배포판을 받는 층을 소스보다 먼저 두어,
# 소스만 바뀐 빌드에서는 배포판을 다시 받지 않는다.
COPY gradlew ./
COPY gradle gradle
RUN ./gradlew --no-daemon --version
COPY . .
RUN ./gradlew --no-daemon :app:bootJar -x test \
 && cp app/build/libs/*.jar /workspace/app.jar

# ── 실행 ──────────────────────────────────────────────────────
FROM eclipse-temurin:25-jre
# 앱 사용자 ID. 개발 컨테이너는 /app/var를 호스트 폴더에 묶으므로 deploy.sh가 호스트 사용자 ID를 넘긴다(root이면 기본값).
ARG APP_UID=1000
# 기본 이미지의 ubuntu 사용자(1000)를 지우고 root가 아닌 앱 사용자를 만든다.
RUN userdel --remove ubuntu 2>/dev/null || true \
 && groupadd --gid "${APP_UID}" gitjoop \
 && useradd --uid "${APP_UID}" --gid gitjoop --no-create-home --home-dir /app --shell /usr/sbin/nologin gitjoop
WORKDIR /app
COPY --from=build /workspace/app.jar /app/app.jar
# 메일·운영자 알림 파일(gitjoop.mail-send.outbox-dir 기본값 var/mail → /app/var/mail)을 앱 사용자가 쓸 수 있게 한다.
RUN mkdir -p /app/var/mail && chown -R gitjoop:gitjoop /app/var
ENV TZ=Asia/Seoul \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75
USER gitjoop
# 8080 일반 웹, 9090 관리 페이지(gitjoop.admin.port)
EXPOSE 8080 9090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
