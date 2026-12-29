# CLAUDE.md — gitjoop-backend 에이전트 길잡이

**기준 문서는 `~/gitjoop/gitjoop-docs`의 `main`입니다(gitjoop-docs `CLAUDE.md` §2.1). 이 파일과 다르면 gitjoop-docs가 기준입니다.**
이 파일은 길 안내만 합니다. 규칙·결정·작업 흐름은 옮겨 적지 않고 문서·절·규칙 ID로 가리킵니다. 200줄까지입니다(`design/06-code-rules.md` B-16, `AgentGuideRulesTest`).

## 1. 먼저 볼 곳

| 알고 싶은 것 | 볼 곳 (gitjoop-docs) |
| --- | --- |
| 티켓 양식·가져가기·브랜치·PR·CI | `CLAUDE.md` §7 |
| 질문·알림 이슈(`to:설계` 등) | `CLAUDE.md` §6 |
| 커밋·Git | `CLAUDE.md` §8 |
| 코드 규칙과 검사 도구, 규칙 ID | `design/06-code-rules.md` §1(표)·§2(도구·검사 자리) |
| 정리·검사 티켓 공통 규칙(기존 테스트 기대값 유지 등) | `design/06-code-rules.md` §6 |
| 모듈·의존 방향·패키지 규칙 | `design/02-architecture.md` §3, `design/01-backend-setup.md` §9 |
| 배치 단계·상태 전이 | `design/02-architecture.md` §2 |
| 데이터 모델 | `design/02-architecture.md` §4 |
| 화면 경로·화면·메일 공용 모델·관리 페이지 | `design/02-architecture.md` §6 |
| 화면 모양·문구 | `design/04-ui-design.md`, `design/DESIGN.md` |
| 템플릿·CSS·JS 작성 | `design/03-frontend-stack.md` |
| 설정값·비밀값·프로필 | `design/01-backend-setup.md` §6·§11, 이 레포 `docs/configuration.md` |
| 배포·컨테이너·로그·관리 페이지 터널 | `design/01-backend-setup.md` §11, 이 레포 `deploy/README.md` |
| 테스트 도구·DB 컨테이너·관리 포트 | `design/01-backend-setup.md` §7 |
| 티켓 목록·순서 | `design/05-tickets.md` §1·§3 |
| 모든 티켓 공통 작업 규칙(역할 경계·따라 고치는 테스트 등) | `design/05-tickets.md` §2 |
| 티켓 본문·수용 기준·건드리는 모듈 | 이 레포의 티켓 이슈 |

티켓의 "건드리는 모듈" 밖을 고쳐야 하거나 규칙이 맞지 않으면 고치기 전에 설계에 묻습니다(gitjoop-docs `CLAUDE.md` §6, `06` G-1).

## 2. 모듈

`core` / `mail` / `batch` / `web` / `app`(실행 조립만). 의존 방향과 금지(`web`↔`batch`)는 `02` §3. Gradle 의존 선언으로 막혀 있어 어기면 컴파일 오류입니다.

## 3. 기능 → 패키지 (`com.gitjoop.<모듈>.<패키지>`)

| 기능 | core | mail | batch | web |
| --- | --- | --- | --- | --- |
| 구독(신청·인증·수신 거부) | `subscription` | `send`(인증·환영 메일) | `schedule`(미인증 정리) | `subscription` |
| 문의(저장·개수 제한·알림·관리 페이지의 확인 표시) | `inquiry` | — | `schedule`(1년 지난 문의 정리) | `inquiry`, `admin`(문의 보기) |
| 하루 배치 흐름·상태 | `run` | — | `schedule` | — |
| 수집(Trending) | `trending` | — | `collect` | — |
| 선별 | — | — | `select` | — |
| 상세 수집(GitHub) | `repo` | — | `detail` | — |
| AI 분석 | `intro` | — | `analyze` | — |
| 레포 설명 | `describe` | — | `describe` | — |
| 레포 교정(운영자가 고친 분류·한 문장 설명) | `describe`(저장·쓰이는 값), `admin`(저장 규칙·A7 값) | — | `analyze`(돌아온 소개의 한 문장 설명) | `admin` |
| LLM 호출(AI 분석·레포 설명 공용) | — | — | `llm` | — |
| 레포 정보 갱신 | `repo` | — | `repoinfo` | — |
| 레포 이미지 | `repoimage` | — | `repoinfo`(받기) | `repoimage` |
| 정기 메일 발송 | `delivery` | `send`, `render` | `send` | — |
| 반송 웹훅 | `webhook` | `bounce` | — | `webhook` |
| 운영자 알림 | `port`(`OperatorAlertPort`) | `alert` | 보내는 쪽(`schedule`·`analyze`. 새 문의는 `core`의 `inquiry`) | — |
| 관리 페이지 | `admin`, `port`(`AdminBatchPort`) | — | `admin` | `admin`, `admin.access` |
| 아카이브·레포 화면 | `archive`(조회), `digest`(내용 조립), `format`(표시 문구) | — | — | `archive` |
| 사이트맵·robots.txt | `archive`(`SitemapQuery`) | — | — | `sitemap` |
| 화면·메일 공용 DTO | `view` | — | — | — |
| 테마 토큰 | `theme`(`theme/theme.yml`) | — | — | — |
| 설정값 | `config`(`GitjoopProperties`) | — | — | — |
| 하루 운영 숫자 | `ops` | — | `schedule`(오늘 행 만들기) | — |
| 개발용 미리 보기 | `sample`(대상별 파일) | — | — | `devpreview` |
| 공통(예외 로그 도우미·웹 공통 모델 속성) | `log`(`LogSafe`) | — | — | `common` |

- `core.view`에는 화면·메일 공용 record·enum만 둡니다(B-14, `ViewRulesTest`). 조립·조회·문구·샘플의 자리는 `02` §3 "패키지 규칙"이 기준입니다. 클래스는 이름으로 찾습니다.
- 새 패키지 이름은 다른 모듈에 같은 기능 패키지가 있으면 그 이름을 씁니다(`02` §3 패키지 규칙).
- 템플릿: 웹 `web/src/main/resources/templates/`(`pages`·`fragments`·`error`·`admin`), 메일 `mail/src/main/resources/templates/mail/`. 정적 파일: `web/src/main/resources/static/`.
- 마이그레이션: `core/src/main/resources/db/migration/`.

## 4. 자주 하는 작업

순서만 적습니다. 지킬 것은 규칙 ID의 본문을 읽습니다.

**화면·메일에 값 하나 더하기** (티켓이 칸을 정한 경우만. 아니면 설계에 요청: `05` §2)
1. `core.view`의 record에 칸을 더합니다(B-14, FS-2, `02` §6.3).
2. 값은 `core`의 서비스·조립 코드에서 채웁니다. 템플릿에서 계산하지 않습니다(FS-1).
3. 웹은 컨트롤러가 모델에 담기만 합니다(B-4, `02` §3). 템플릿 표시는 프론트엔드 티켓 몫입니다(`01` §9, `05` §2).
4. 개발용 샘플(`core.sample`의 `DigestSamples` 등)과 그 테스트, record를 만드는 테스트의 생성자 인자를 맞춥니다(`06` §6-2).

**배치 단계 고치기**
1. `02` §2.3·§2.5에서 단계의 규칙을 확인합니다. 단계 클래스는 `batch`의 `*Step`, 흐름은 `schedule.DailyBatchRunner`입니다.
2. 시간은 `Clock`으로(B-1), 트랜잭션 자리는 B-5, 조회 자리는 `02` §3 "조회의 자리".
3. 외부 연동 인터페이스에 래퍼를 두지 않습니다(`02` §3).
4. 단계 테스트는 `batch` 테스트, 하루 흐름 전체는 `app` 인수 테스트입니다.

**마이그레이션 더하기**
1. `core/src/main/resources/db/migration/`에 새 파일만 더합니다. 이미 main에 들어간 파일은 고치지 않습니다(B-7, `:core:checkMigrationsUnchanged`).
2. 파일 이름 형식은 `core` 테스트 `schema.MigrationNamingTest`가 봅니다(예: `V2026_12_12_1400__subscriber_welcome_run.sql`).
3. 엔티티를 맞춥니다. 앱은 `ddl-auto: validate`라 어긋나면 시작하지 못합니다.

**운영자 알림 종류 더하기**
1. 알림 종류 enum `AlertType`에 값을 더합니다(자리는 `02` §3, 클래스는 이름으로 찾습니다). 따라 고칠 테스트(`ViewContractTest`)는 `05` §2.
2. 문구는 `mail.alert.OperatorAlertContent`, 보내는 쪽은 `OperatorAlertPort`를 부르는 `batch` 코드입니다.
3. 언제 보내는지는 `02` §2(상태 전이·단계)와 `01` §5.4.
4. 확인은 가짜 `RecordingOperatorAlerts`(인수 테스트)와 `mail.alert` 테스트.

## 5. 빠른 확인 명령

아래는 실제로 돌려 본 명령입니다. **PR 전에는 늘 `./gradlew check` 전체를 돌립니다**(gitjoop-docs `CLAUDE.md` §7.3).

```bash
./gradlew :web:test                                           # 모듈 하나의 테스트
./gradlew :app:test --tests 'com.gitjoop.architecture.*'      # 구조 검사(ArchUnit, B-16)만
./gradlew :core:test --tests 'com.gitjoop.core.schema.MigrationNamingTest'   # 한 클래스
./gradlew spotlessApply                                       # Java 형식 맞추기(B-8)
./gradlew checkstyleMain checkstyleTest                       # Checkstyle(B-6·G-1·C-*)만
./gradlew check                                               # PR 전 전체
```

- DB(Testcontainers `postgres:18`, Docker 필요)를 쓰는 테스트는 `core`·`mail`·`batch`·`app`에 있습니다. `web` 테스트는 DB 없이 돕니다.
- 실제 서버를 띄우는 테스트는 `gitjoop.admin.port=0`을 넘깁니다(`01` §7).
- 로컬 실행은 `README.md`, 하루 배치 한 번 돌리기는 `docs/batch.md`, 그리고 `01` §7.

## 6. 테스트 자리

| 무엇 | 어디 |
| --- | --- |
| 인수 테스트 | `app/src/test/java/com/gitjoop/acceptance/`(기능별 패키지, 바탕은 `support.AcceptanceTest`) |
| 외부 연동 가짜(인수 테스트) | `acceptance/support`: `FakeTrendingClient`·`FakeGitHubClient`·`FakeLlmClient`·`RecordingMailSender`·`RecordingOperatorAlerts`, 묶음 `FakeExternalConfiguration` |
| `local` 프로필 가짜(운영 코드) | `batch`의 `LocalFakeTrendingClient`·`LocalGitHubClient`, `mail`의 `FileMailSender`·`FileOperatorAlertSender` |
| testFixtures 도우미 | `core/src/testFixtures/.../core/testsupport/`: `PostgresContainerConfiguration`·`DatabaseCleaner`·`MutableClock`·`TestGitjoopProperties`·`ModuleBoundaryCompiler` |
| 구조 규칙 테스트(ArchUnit 등) | `app/src/test/java/com/gitjoop/architecture/` (`06` §2.1) |
| 템플릿·CSS·렌더링·주석 규칙 테스트 | `web`·`mail`의 `rules` 패키지 (`06` §2.1) |
| Checkstyle 설정 | `config/checkstyle/main.xml`·`test.xml` |

규칙 검사를 새로 두면 어긴 예시가 실패한다는 테스트를 함께 둡니다(`06` §6-3).

## 7. 하지 말 것 (본문은 `design/06-code-rules.md`)

- 검사 끄기·대상에서 빼기·예외 목록: G-1, `06` §6-1
- 기존 테스트의 기대값 바꾸기: `06` §6-2
- 시스템 시계 직접 읽기: B-1 / 표준 출력: B-2 / 필드 주입: B-3 / 계층 건너뛰기: B-4
- 넓은 catch: B-6 / 적용된 마이그레이션 고치기: B-7 / 비밀값 커밋: B-10
- 기능 패키지 순환: B-13 / `core.view`에 record·enum 아닌 클래스: B-14
- 템플릿 안의 계산: FS-1 / 바깥 주소: W-1 / `th:utext`: W-2 / 토큰 밖 색 값: W-3, FS-6
- 인라인 스크립트: FS-7 / 메일에 쓰지 않는 것: M-1
- 운영 코드 주석: C-1~C-3
- 외부 연동 인터페이스 래퍼: `02` §3
