# gitjoop-backend

깃줍(gitjoop) 백엔드·웹 화면 코드 레포입니다.

- 기획·설계 문서: [git-joop/gitjoop-docs](https://github.com/git-joop/gitjoop-docs)
- 티켓: 이 레포의 GitHub Issues (`BE-xxx`, `FE-xxx`, `TE-xxx`)

## 개발 환경

- Java 25 (Gradle toolchain이 없으면 자동으로 받습니다), Docker
- 빌드·테스트: `./gradlew build` (DB 테스트는 Testcontainers로 `postgres:18`을 띄웁니다)
- 로컬 실행: `./gradlew :app:bootRun --args='--spring.profiles.active=local'`
  - 루트 `compose.yaml`의 `postgres:18`이 함께 뜨고, Flyway가 스키마를 만든 뒤 JPA가 검증(`ddl-auto: validate`)합니다.
  - 8080 포트가 사용 중이면 `--server.port=18080`을 덧붙입니다.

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
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | `spring.datasource.*` | `local`은 Docker Compose가 넘김 |
| `GITHUB_TOKEN`, `ANTHROPIC_API_KEY`, `RESEND_API_KEY`, `RESEND_WEBHOOK_SECRET` | `gitjoop.secrets.*` | 비밀값. 레포에 넣지 않음 |
| `DISCORD_WEBHOOK_URL` | `gitjoop.secrets.discord-webhook-url` | 비밀값. 레포에 넣지 않음. `local`이 아니면 필수, `https://`로 시작 (운영자 알림) |

나머지 키와 기본값은 `core`의 `GitjoopProperties`와 `app`의 `application.yml`을 봅니다.

## 하루 배치 (스케줄러)

- 앱이 뜨면 `batch`의 스케줄러가 10초마다 tick을 돌며 `daily_run` 상태와 현재 시각(KST)을 보고 다음 단계를 부릅니다(05:00~05:04 수집 시작, 08:00~08:04 발송). 규칙은 gitjoop-docs `design/02-architecture.md` §2.
- `gitjoop.schedule.enabled=false`이면 `@Scheduled` 작업(하루 배치 tick, 미인증 신청 정리)이 등록되지 않습니다(기본 `true`, `local` 프로필은 `false`). 앱 전체를 띄우는 테스트도 모두 끕니다.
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
- `local` 프로필은 스케줄러가 꺼져 있어(`application-local.yml`의 `gitjoop.schedule.enabled: false`) 하루 배치는 이 명령으로만 돕니다.
- 끝나도 앱은 계속 떠 있으니 `/archive`에서 결과를 보고, 메일(미리보기 1통)은 `var/mail`에서 봅니다.

## 템플릿 미리 보기 (프론트엔드용)

`local` 프로필에서 가짜 데이터(`core`의 `SampleViews`)로 템플릿을 볼 수 있습니다.

- 목록: `GET /_dev/preview`
- 형식: `GET /_dev/preview/{템플릿 경로}?scenario={이름}` (시나리오를 빼면 첫 번째 시나리오)
  - 예: `/_dev/preview/pages/archive-detail?scenario=full`, `/_dev/preview/mail/daily.txt?scenario=preview`
- 시나리오: digest `full`·`preview`·`small`, W1 `latest`·`none`, archive `list`·`empty`, repo `with-intro`·`no-intro`,
  form `blank`·`invalid-email`·`consent-required`, alert `collect-failed`·`collect-missed`·`send-missed`·`send-interrupted`·`ai-cost-limit`,
  W4 `preview-mode`·`live`, 그 밖의 화면 `default`
