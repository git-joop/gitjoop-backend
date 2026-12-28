# gitjoop-backend

깃줍(gitjoop) 백엔드·웹 화면 코드 레포입니다.

- 기획·설계 문서: [git-joop/gitjoop-docs](https://github.com/git-joop/gitjoop-docs)
- 티켓: 이 레포의 GitHub Issues (`BE-xxx`, `FE-xxx`, `TE-xxx`)

## 개발 환경

- Java 25 (Gradle toolchain이 없으면 자동으로 받습니다), Docker
- 빌드·테스트·코드 규칙 검사: `./gradlew check` (DB 테스트는 Testcontainers로 `postgres:18`을 띄웁니다). 규칙은 gitjoop-docs `design/06-code-rules.md`
- 형식은 `./gradlew spotlessApply` (palantir-java-format, Java 파일만. 템플릿·CSS·YAML은 바꾸지 않음). `./gradlew check`가 `spotlessCheck`로 형식 위반을 막습니다.
- 구조 검사: ArchUnit(`app/src/test/java/com/gitjoop/architecture/`, B-1~B-5·FS-2·G-1)과 Checkstyle(`config/checkstyle/main.xml`·`test.xml`, B-6·G-1)이 `./gradlew check`에서 돕니다.
- 클론마다 한 번 커밋 전 비밀값 검사(gitleaks) hook을 켭니다. worktree도 같은 설정을 씁니다.

  ```bash
  git config core.hooksPath .githooks
  ```

  `.githooks/pre-commit`이 스테이징한 내용을 `gitleaks git --pre-commit --staged`로 검사합니다. gitleaks 8.30.1 실행 파일이 없으면 Docker 이미지 `ghcr.io/gitleaks/gitleaks:v8.30.1`을 씁니다(둘 다 없으면 커밋이 멈춥니다).
- `git blame`이 형식만 바꾼 커밋(Spotless 전체 정리)을 건너뛰게 클론마다 한 번 설정합니다. 건너뛸 커밋은 `.git-blame-ignore-revs`에 있습니다.

  ```bash
  git config blame.ignoreRevsFile .git-blame-ignore-revs
  ```
- 로컬 실행: `./gradlew :app:bootRun --args='--spring.profiles.active=local'`
  - 루트 `compose.yaml`의 `postgres:18`이 함께 뜨고, Flyway가 스키마를 만든 뒤 JPA가 검증(`ddl-auto: validate`)합니다.
  - 8080 포트가 사용 중이면 `--server.port=18080`을 덧붙입니다.

## CI

`.github/workflows/ci.yml`이 main 대상 PR과 main 푸시에서 두 작업을 돌립니다. 둘 다 통과해야 머지합니다.

| 작업 | 하는 일 |
| --- | --- |
| `check` | `./gradlew check`: 테스트, 코드 규칙 검사, 마이그레이션 검사(`:core:checkMigrationsUnchanged`). 실패하면 테스트 보고서(`**/build/reports/tests/`)를 아티팩트 `test-reports`로 올립니다. |
| `gitleaks` | `gitleaks git --redact`로 히스토리 전체의 비밀값을 검사합니다. 테스트용 가짜 값 3곳은 `.gitleaksignore`에 지문으로 적혀 있고, 새 탐지는 지문을 더하지 않고 값을 고칩니다. |

마이그레이션 검사는 `core/src/main/resources/db/migration/`에서 이미 main에 들어간 파일을 고치거나 지우거나 이름을 바꾸면 실패합니다(새 파일 추가만 허용). PR·로컬에서는 `git merge-base HEAD origin/main`과, main 푸시에서는 `HEAD^`와 비교하고, `origin/main`이 없는 클론에서는 "비교 기준 없음"을 출력하고 넘어갑니다.

## 모듈

| 모듈 | 하는 일 | 의존 |
| --- | --- | --- |
| `core` | 엔티티·리포지토리, 화면·메일 공용 DTO(`view`), 설정값, `theme.yml`, Flyway SQL | 없음 |
| `mail` | 메일 렌더링·템플릿, `MailSender` | `core` |
| `batch` | 하루 배치, Trending·GitHub·LLM 클라이언트 | `core`, `mail` |
| `web` | 컨트롤러, 웹 템플릿, `static/` | `core`, `mail` |
| `app` | 실행 조립 (`GitjoopApplication`, `application.yml`) | `batch`, `web` |

`batch`와 `web`은 서로 참조하지 않습니다 (DEC-18). 참조하면 컴파일 오류가 납니다.

## 설정값

필수 값이 비어 있으면 앱이 시작되지 않습니다. `local` 프로필은 `application-local.yml`에 값이 들어 있습니다.

| 환경 변수 | 설정 키 | 비고 |
| --- | --- | --- |
| `GITJOOP_PUBLIC_BASE_URL` | `gitjoop.public-base-url` | 필수 |
| `GITJOOP_OPERATOR_ADDRESS` | `gitjoop.mail.operator-address` | 필수, 1개 |
| `GITJOOP_FROM_ADDRESS` | `gitjoop.mail.from-address` | 필수 |
| `GITJOOP_PREVIEW_MODE` | `gitjoop.mail.preview-mode` | 기본 `true` |
| `GITJOOP_SITE_CONTACT` | `gitjoop.site.contact` | 선택. 처리방침 문의처. 비면 처리방침에 주소 대신 안내 문장이 나옴 |
| `GITJOOP_DESCRIBE_SINCE` | `gitjoop.describe.since` | 선택. KST 날짜 `YYYY-MM-DD`. 이 날짜부터 공개된 소개가 있는 레포의 레포 설명을 만듦. 비면 레포 설명을 만들지 않음 |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | `spring.datasource.*` | `local`은 Docker Compose가 넘김 |
| `GITHUB_TOKEN`, `ANTHROPIC_API_KEY`, `RESEND_API_KEY`, `RESEND_WEBHOOK_SECRET` | `gitjoop.secrets.*` | 비밀값. 레포에 넣지 않음 |
| `DISCORD_WEBHOOK_URL` | `gitjoop.secrets.discord-webhook-url` | 비밀값. 레포에 넣지 않음. `local`이 아니면 필수, `https://`로 시작 (운영자 알림) |
| `GITJOOP_ADMIN_PORT` | `gitjoop.admin.port` | 관리 페이지 포트. 기본 `9090`. 실제 서버를 띄우는 테스트는 `0`(무작위) |
| `GITJOOP_ADMIN_ADDRESS` | `gitjoop.admin.address` | 관리 페이지를 여는 주소. 기본 `127.0.0.1`, 컨테이너는 `0.0.0.0` |

나머지 키와 기본값은 `core`의 `GitjoopProperties`와 `app`의 `application.yml`을 봅니다.

## 운영·개발 컨테이너

홈서버 1대에 **운영**(앱 + DB)과 **개발**(앱 + DB)을 Docker Compose로 따로 띄웁니다(gitjoop-docs `design/01-backend-setup.md` §11). 두 스택은 프로젝트 이름(`gitjoop-prod`·`gitjoop-dev`), 네트워크, DB 볼륨(`gitjoop-prod-db`·`gitjoop-dev-db`), 설정 파일(`deploy/prod.env`·`deploy/dev.env`)이 따로라 개발 앱은 운영 DB에 닿지 않습니다. 빌드·테스트는 컨테이너 밖 호스트에서 하고, 이미지는 루트 `Dockerfile`이 테스트 없이 `bootJar`로 만듭니다.

| 프로필 | `local` (`bootRun`) | `dev` (개발 컨테이너) | 운영 (프로필 없음) |
| --- | --- | --- | --- |
| Trending·GitHub·Claude | 가짜 | 실제 | 실제 |
| 메일·운영자 알림 | 파일 | 파일 | Resend·디스코드 |
| 스케줄러·07:50 마감 | 끔 | 끔 | 켬 |
| 꼭 필요한 비밀값 | 없음 | `GITHUB_TOKEN`, `ANTHROPIC_API_KEY` (`RESEND_API_KEY`에 값이 있으면 뜨지 않음) | 모두 |
| 배치 돌리는 법 | `--run-daily-batch`, 관리 페이지 | 관리 페이지 | 스케줄러, 관리 페이지 |

| 컨테이너 | 일반 웹 | 관리 페이지 | 메모리 (스왑 안 씀) | `oom_score_adj` |
| --- | --- | --- | --- | --- |
| 운영 앱 / DB | `127.0.0.1:8080` | `127.0.0.1:9090` | `1536m` / `1g` | `-500` |
| 개발 앱 / DB | `127.0.0.1:8081` | `127.0.0.1:9091` | `1g` / `512m` | `500` |

포트는 모두 `127.0.0.1`에만 열리고 DB 포트는 내보내지 않습니다(DB는 `docker compose -f deploy/compose.prod.yaml exec db psql -U {계정} gitjoop`).

### 처음 띄우기

```bash
cp deploy/prod.env.example deploy/prod.env   # 운영: 비밀값 전부와 필수 설정
cp deploy/dev.env.example deploy/dev.env     # 개발: GITHUB_TOKEN·ANTHROPIC_API_KEY·필수 설정·개발 DB 계정만
```

- 줄마다 붙은 설명을 보고 값을 채웁니다. 두 파일은 깃 제외(`.gitignore`)입니다. 운영과 개발의 DB 비밀번호는 다르게 둡니다.
- 개발 파일에는 `RESEND_API_KEY`·`RESEND_WEBHOOK_SECRET`·`DISCORD_WEBHOOK_URL`·운영 DB 접속 정보를 넣지 않습니다. 개발의 `GITJOOP_PUBLIC_BASE_URL`은 `http://localhost:8081`입니다.
- 선택 항목(`#`으로 막힌 줄)은 기본값을 쓰려면 그대로 둡니다. `NAME=`처럼 빈 값으로 두면 빈 문자열이 넘어갑니다.
- DB 계정은 `POSTGRES_USER`·`POSTGRES_PASSWORD`에 적습니다. DB 컨테이너가 이 값으로 계정을 만들고, 앱은 compose가 넘기는 `DB_USERNAME`·`DB_PASSWORD`(= 이 값)로 접속합니다. 계정은 DB 볼륨을 처음 만들 때만 정해지므로 나중에 바꾸려면 DB 안에서 바꿉니다.

### 배포

```bash
deploy/deploy.sh dev    # 개발: 아무 브랜치·아무 시각
deploy/deploy.sh prod   # 운영: main 브랜치, 커밋하지 않은 변경 없음, KST 05:00~08:10 밖일 때만
```

- 이미지를 만들고 `docker compose up -d`로 바꿔 띄웁니다. 옛 앱은 SIGTERM을 받고 최대 40초(`stop_grace_period`) 안에 멈춥니다.
- `prod`는 하루 배치가 도는 05:00~08:10(KST, 양 끝 포함)에는 멈춥니다. 발송 도중 멈추면 남은 구독자가 그날 메일을 못 받기 때문입니다. 조건이 맞지 않으면 이유를 찍고 0이 아닌 값으로 끝납니다.
- `DEPLOY_NOW_KST=HH:MM`으로 시각 검사의 지금 시각을 바꿀 수 있고, `DEPLOY_DRY_RUN=1`이면 검사만 하고 빌드·배포는 하지 않습니다.
- `deploy/test.sh`는 배포 스크립트의 검사, 예제 `.env`로 만든 compose 설정 값(포트·메모리·이름·DB 로그 설정), 깃 제외를 확인합니다(Docker Compose 필요, 이미지는 만들지 않음).

### 로그 보기

```bash
docker compose -f deploy/compose.prod.yaml logs -f app     # 개발은 compose.dev.yaml
docker compose -f deploy/compose.prod.yaml ps
```

로그는 `json-file`로 컨테이너마다 `10m` × 5개까지 남습니다.

DB 로그에는 오류 문장(`ERROR:` 줄)만 남고 `DETAIL`과 실패한 SQL은 남지 않습니다. 이메일 주소가 로그에 남지 않게 하는 설정입니다(두 compose 파일의 `db` `command`).

### 개발 메일 파일

개발 앱은 메일과 운영자 알림을 보내지 않고 파일로 남깁니다. 컨테이너의 `/app/var`가 호스트의 `var/dev-outbox`에 묶여 있어 파일은 레포의 **`var/dev-outbox/mail/`** 에 생깁니다(`gitjoop.mail-send.outbox-dir` 기본값 `var/mail`). `deploy.sh dev`가 이 폴더를 미리 만들고, 앱 사용자 ID를 배포한 호스트 사용자와 맞춥니다.

### 관리 페이지 (SSH 터널)

관리 페이지는 서버의 `127.0.0.1`에만 열리므로 SSH 터널로 엽니다.

```bash
ssh -L 19090:127.0.0.1:9090 -L 19091:127.0.0.1:9091 {서버}
```

그다음 `http://localhost:19090/admin`(운영), `http://localhost:19091/admin`(개발)을 엽니다. 개발 웹은 공개하지 않으므로 `-L 18081:127.0.0.1:8081`을 더해 `http://localhost:18081`로 봅니다.

## 하루 배치 (스케줄러)

- 앱이 뜨면 `batch`의 스케줄러가 10초마다 tick을 돌며 `daily_run` 상태와 현재 시각(KST)을 보고 다음 단계를 부릅니다(05:00~05:04 수집 시작, 08:00~08:04 발송). 규칙은 gitjoop-docs `design/02-architecture.md` §2.
- 하루 배치와 따로 도는 작업이 두 개 있습니다. 규칙은 같은 문서 §2.7.
  - 레포 정보 갱신: 매일 03:30 KST (`gitjoop.schedule.repo-info-cron`, 기본 `0 30 3 * * *`)
  - 레포 설명 만들기: 매일 08:30 KST (`gitjoop.schedule.repo-description-cron`, 기본 `0 30 8 * * *`). `gitjoop.describe.since`가 비어 있으면 아무것도 하지 않습니다.
- `gitjoop.schedule.enabled=false`이면 `@Scheduled` 작업(하루 배치 tick, 미인증 신청 정리, 레포 정보 갱신, 레포 설명 만들기)이 등록되지 않습니다(기본 `true`, `local` 프로필은 `false`). 앱 전체를 띄우는 테스트도 모두 끕니다.
- 간격: `gitjoop.schedule.tick-interval`(기본 `10s`), `gitjoop.schedule.pending-cleanup-interval`(기본 `1h`).

### 관리용 명령: 하루 배치를 한 번에 돌리기 (`local` 전용)

시각과 상관없이 하루 배치(수집 → 선별 → 상세 수집 → AI 분석 → 메일 준비 → 발송)를 끝까지 돕니다. 외부 연동은 `local` 가짜 빈이라 외부 요청이 없고, 07:50 마감은 꺼져 있습니다.

```bash
# 오늘(KST)
./gradlew :app:bootRun --args='--spring.profiles.active=local --run-daily-batch'
# 날짜 지정. 쉼표로 여러 날짜를 주면 차례로 돕니다(순위 변화를 보려면 연속한 날짜 2개)
./gradlew :app:bootRun --args='--spring.profiles.active=local --run-daily-batch=2026-11-27,2026-11-28'
```

- 그 날짜의 `daily_run`이 없으면 만들어서 끝까지 돌고, 중간 상태면 이어서 돌고, 이미 끝난 날(`SENT`, `MISSED` 등)은 건너뜁니다. 다시 돌리려면 DB에서 그날 행을 지웁니다.
- `local` 프로필은 스케줄러가 꺼져 있어(`application-local.yml`의 `gitjoop.schedule.enabled: false`) 하루 배치가 저절로 돌지 않습니다. 이 명령이나 관리 페이지(`http://localhost:9090/admin`)로 돌립니다.
- 끝나도 앱은 계속 떠 있으니 `/archive`에서 결과를 보고, 메일(미리보기 1통)은 `var/mail`에서 봅니다.

## 템플릿 미리 보기 (프론트엔드용)

`local` 프로필에서 가짜 데이터(`core`의 `sample` 패키지)로 템플릿을 볼 수 있습니다.

- 목록: `GET /_dev/preview` (볼 수 있는 템플릿과 시나리오 이름은 모두 여기서 봅니다)
- 형식: `GET /_dev/preview/{템플릿 경로}?scenario={이름}` (시나리오를 빼면 첫 번째 시나리오)
  - 예: `/_dev/preview/pages/archive-detail?scenario=full`, `/_dev/preview/mail/daily.txt?scenario=preview`
