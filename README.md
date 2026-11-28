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

나머지 키와 기본값은 `core`의 `GitjoopProperties`와 `app`의 `application.yml`을 봅니다.

## 템플릿 미리 보기 (프론트엔드용)

`local` 프로필에서 가짜 데이터(`core`의 `SampleViews`)로 템플릿을 볼 수 있습니다.

- 목록: `GET /_dev/preview`
- 형식: `GET /_dev/preview/{템플릿 경로}?scenario={이름}` (시나리오를 빼면 첫 번째 시나리오)
  - 예: `/_dev/preview/pages/archive-detail?scenario=full`, `/_dev/preview/mail/daily.txt?scenario=preview`
- 시나리오: digest `full`·`preview`·`small`, W1 `latest`·`none`, archive `list`·`empty`, repo `with-intro`·`no-intro`,
  form `blank`·`invalid-email`·`consent-required`, alert `collect-failed`·`collect-missed`·`send-missed`·`send-interrupted`·`ai-cost-limit`,
  W4 `preview-mode`·`live`, 그 밖의 화면 `default`
