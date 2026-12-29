# 설정값

환경 변수와 설정 키, 프로필(`local`·`dev`·운영)마다 다른 점을 다룹니다. 운영·개발 컨테이너의 설정 파일을 만드는 법은 [deploy/README.md](../deploy/README.md#처음-띄우기)에 있습니다.

필수 값이 비어 있으면 앱이 시작되지 않습니다. `local` 프로필은 `application-local.yml`에 값이 들어 있습니다.

| 환경 변수 | 설정 키 | 비고 |
| --- | --- | --- |
| `GITJOOP_PUBLIC_BASE_URL` | `gitjoop.public-base-url` | 필수 |
| `GITJOOP_OPERATOR_ADDRESS` | `gitjoop.mail.operator-address` | 필수, 1개 |
| `GITJOOP_FROM_ADDRESS` | `gitjoop.mail.from-address` | 필수 |
| `GITJOOP_PREVIEW_MODE` | `gitjoop.mail.preview-mode` | 기본 `true` |
| `GITJOOP_SITE_CONTACT` | `gitjoop.site.contact` | 선택. 처리방침과 문의 페이지에 보이는 메일 주소. 비면 처리방침에는 주소 대신 안내 문장이 나오고, 문의 페이지에서는 주소가 든 문장이 빠짐 |
| `GITJOOP_NAVER_SITE_VERIFICATION` | `gitjoop.site.naver-verification` | 선택. 네이버 서치어드바이저가 준 소유 확인 태그의 `content` 값. 영문·숫자·`-`·`_`만. 비면 태그가 나오지 않음 |
| `GITJOOP_DESCRIBE_SINCE` | `gitjoop.describe.since` | 선택. KST 날짜 `YYYY-MM-DD`. 이 날짜부터 공개된 소개가 있는 레포의 레포 설명을 만듦. 비면 레포 설명을 만들지 않음 |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | `spring.datasource.*` | `local`은 Docker Compose가 넘김 |
| `GITHUB_TOKEN`, `ANTHROPIC_API_KEY`, `RESEND_API_KEY`, `RESEND_WEBHOOK_SECRET` | `gitjoop.secrets.*` | 비밀값. 레포에 넣지 않음 |
| `DISCORD_WEBHOOK_URL` | `gitjoop.secrets.discord-webhook-url` | 비밀값. 레포에 넣지 않음. `local`이 아니면 필수, `https://`로 시작 (운영자 알림) |
| `GITJOOP_ADMIN_PORT` | `gitjoop.admin.port` | 관리 페이지 포트. 기본 `9090`. 실제 서버를 띄우는 테스트는 `0`(무작위) |
| `GITJOOP_ADMIN_ADDRESS` | `gitjoop.admin.address` | 관리 페이지를 여는 주소. 기본 `127.0.0.1`, 컨테이너는 `0.0.0.0` |

나머지 키와 기본값은 `core`의 `GitjoopProperties`와 `app`의 `application.yml`을 봅니다.

## 프로필

| 프로필 | `local` (`bootRun`) | `dev` (개발 컨테이너) | 운영 (프로필 없음) |
| --- | --- | --- | --- |
| Trending·GitHub·Claude | 가짜 | 실제 | 실제 |
| 메일·운영자 알림 | 파일 | 파일 | Resend·디스코드 |
| 스케줄러·07:50 마감 | 끔 | 끔 | 켬 |
| 꼭 필요한 비밀값 | 없음 | `GITHUB_TOKEN`, `ANTHROPIC_API_KEY` (`RESEND_API_KEY`에 값이 있으면 뜨지 않음) | 모두 |
| 배치 돌리는 법 | `--run-daily-batch`, 관리 페이지 | 관리 페이지 | 스케줄러, 관리 페이지 |
