<picture>
  <source media="(prefers-color-scheme: dark)" srcset="web/src/main/resources/static/brand/svg/logo-horizontal-dark.svg">
  <img src="web/src/main/resources/static/brand/svg/logo-horizontal.svg" alt="깃줍" height="48">
</picture>

GitHub Trending 탑10에 새로 올라온 저장소를 AI로 분석해 매일 아침 한국어 메일로 보내는 서비스입니다. 이 레포에는 백엔드와 웹 화면이 함께 있습니다.

https://gitjoop.com

## 하루 흐름

```mermaid
flowchart LR
    A["수집<br/>05:00 GitHub Trending"] --> B["선별<br/>새로 들어온·돌아온·계속 있는"] --> C["AI 분석<br/>한국어 소개"] --> D["발송<br/>08:00 메일"]
```

시각은 KST이고, 자세한 내용은 [docs/batch.md](docs/batch.md)에 있습니다.

## 기술 스택

Java 25, Spring Boot 4.2, Thymeleaf, Spring Data JPA, PostgreSQL 18, Flyway, Claude API, Resend, Docker Compose

## 모듈

| 모듈 | 하는 일 | 의존 |
| --- | --- | --- |
| `core` | 엔티티·리포지토리, 화면·메일 공용 DTO(`view`), 설정값, `theme.yml`, Flyway SQL | 없음 |
| `mail` | 메일 렌더링·템플릿, `MailSender` | `core` |
| `batch` | 하루 배치, Trending·GitHub·LLM 클라이언트 | `core`, `mail` |
| `web` | 컨트롤러, 웹 템플릿, `static/` | `core`, `mail` |
| `app` | 실행 조립 (`GitjoopApplication`, `application.yml`) | `batch`, `web` |

`batch`와 `web`은 서로 참조하지 않습니다 (DEC-18). 참조하면 컴파일 오류가 납니다.

## 빠른 시작

- Java 25 (Gradle toolchain이 없으면 자동으로 받습니다), Docker
- 로컬 실행: `./gradlew :app:bootRun --args='--spring.profiles.active=local'`
  - 루트 `compose.yaml`의 `postgres:18`이 함께 뜨고, Flyway가 스키마를 만든 뒤 JPA가 검증(`ddl-auto: validate`)합니다.
  - 8080 포트가 사용 중이면 `--server.port=18080`을 덧붙입니다.
- 빌드·테스트·코드 규칙 검사: `./gradlew check`

## 더 보기

- [docs/development.md](docs/development.md): 검사·형식·커밋 hook, CI, 템플릿 미리 보기
- [docs/configuration.md](docs/configuration.md): 환경 변수와 설정 키, 프로필(`local`·`dev`·운영) 차이
- [docs/batch.md](docs/batch.md): 하루 배치와 스케줄러, 하루 배치를 한 번에 돌리는 명령
- [deploy/README.md](deploy/README.md): 운영·개발 컨테이너, 배포, 로그, 관리 페이지
- 티켓: 이 레포의 GitHub Issues (`BE-xxx`, `FE-xxx`, `TE-xxx`)
- 기획·설계 문서: 내부 문서(비공개)

## 라이선스

코드는 공개돼 있지만 사용을 허락하는 라이선스는 없습니다. 함께 든 글꼴은 각자의 라이선스(`web/src/main/resources/static/fonts/`의 `OFL-*.txt`)를 따릅니다. 분류 타일의 아이콘(GitHub Octicons)은 MIT 라이선스(`web/src/main/resources/static/licenses/MIT-Octicons.txt`)를 따릅니다.
