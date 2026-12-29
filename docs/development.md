# 개발 환경

검사·형식·커밋 hook 같은 개발 설정, CI, 템플릿 미리 보기를 다룹니다. 필요한 것과 로컬 실행은 [README의 빠른 시작](../README.md#빠른-시작)에 있습니다.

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

## CI

`.github/workflows/ci.yml`이 main 대상 PR과 main 푸시에서 돕니다. `check`와 `gitleaks`가 모두 통과해야 머지합니다. 로컬에서는 그대로 `./gradlew check` 하나로 같은 검사를 모두 돌립니다.

| 작업 | 하는 일 |
| --- | --- |
| `part (…)` | `./gradlew check`를 러너 다섯 개에 나눠 동시에 돌립니다. `core`, `batch`는 그 모듈의 테스트, `app-acceptance`와 `app-rest`는 `app` 테스트를 `com.gitjoop.acceptance` 패키지와 그 밖으로 나눈 것(`.github/ci/app-split.init.gradle.kts`), `rest`는 `check`에서 이 테스트들만 뺀 나머지입니다. 새 모듈과 새 검사 작업은 저절로 `rest`에 듭니다. 실패하면 테스트 보고서(`**/build/reports/tests/`)를 아티팩트 `test-reports-<이름>`으로 올립니다. |
| `check` | `part`를 모두 기다립니다. 하나라도 실패하거나 취소되거나 건너뛰면 실패합니다. 모두 통과하면 `.github/ci/verify.sh`가 돈 Gradle 작업을 `check --dry-run`의 목록과, 돈 테스트 클래스를 소스의 테스트 클래스와 비교해 빠진 것이 있으면 실패합니다. |
| `gitleaks` | `gitleaks git --redact`로 히스토리 전체의 비밀값을 검사합니다. 테스트용 가짜 값 3곳은 `.gitleaksignore`에 지문으로 적혀 있고, 새 탐지는 지문을 더하지 않고 값을 고칩니다. |

같은 PR에 새 커밋을 올리면 앞 실행은 취소됩니다. main 실행은 취소하지 않습니다.

마이그레이션 검사(`:core:checkMigrationsUnchanged`, `part (rest)`)는 `core/src/main/resources/db/migration/`에서 이미 main에 들어간 파일을 고치거나 지우거나 이름을 바꾸면 실패합니다(새 파일 추가만 허용). PR·로컬에서는 `git merge-base HEAD origin/main`과, main 푸시에서는 `HEAD^`와 비교하고, `origin/main`이 없는 클론에서는 "비교 기준 없음"을 출력하고 넘어갑니다.

## 템플릿 미리 보기 (프론트엔드용)

`local` 프로필에서 가짜 데이터(`core`의 `sample` 패키지)로 템플릿을 볼 수 있습니다.

- 목록: `GET /_dev/preview` (볼 수 있는 템플릿과 시나리오 이름은 모두 여기서 봅니다)
- 형식: `GET /_dev/preview/{템플릿 경로}?scenario={이름}` (시나리오를 빼면 첫 번째 시나리오)
  - 예: `/_dev/preview/pages/archive-detail?scenario=full`, `/_dev/preview/mail/daily.txt?scenario=preview`
