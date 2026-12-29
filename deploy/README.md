# 운영·개발 컨테이너

운영·개발 컨테이너의 구성, 처음 띄우기, 배포, 로그 보기, 개발 메일 파일, 관리 페이지를 다룹니다. 명령은 모두 레포 루트에서 돌립니다. `local`·`dev`·운영 프로필의 차이는 [docs/configuration.md의 프로필 표](../docs/configuration.md#프로필)에 있습니다.

홈서버 1대에 **운영**(앱 + DB)과 **개발**(앱 + DB)을 Docker Compose로 따로 띄웁니다(gitjoop-docs `design/01-backend-setup.md` §11). 두 스택은 프로젝트 이름(`gitjoop-prod`·`gitjoop-dev`), 네트워크, DB 볼륨(`gitjoop-prod-db`·`gitjoop-dev-db`), 설정 파일(`deploy/prod.env`·`deploy/dev.env`)이 따로라 개발 앱은 운영 DB에 닿지 않습니다. 빌드·테스트는 컨테이너 밖 호스트에서 하고, 이미지는 루트 `Dockerfile`이 테스트 없이 `bootJar`로 만듭니다.

| 컨테이너 | 일반 웹 | 관리 페이지 | 메모리 (스왑 안 씀) | `oom_score_adj` |
| --- | --- | --- | --- | --- |
| 운영 앱 / DB | `127.0.0.1:8080` | `127.0.0.1:9090` | `1536m` / `1g` | `-500` |
| 개발 앱 / DB | `127.0.0.1:8081` | `127.0.0.1:9091` | `1g` / `512m` | `500` |

포트는 모두 `127.0.0.1`에만 열리고 DB 포트는 내보내지 않습니다(DB는 `docker compose -f deploy/compose.prod.yaml exec db psql -U {계정} gitjoop`).

## 처음 띄우기

```bash
cp deploy/prod.env.example deploy/prod.env   # 운영: 비밀값 전부와 필수 설정
cp deploy/dev.env.example deploy/dev.env     # 개발: GITHUB_TOKEN·ANTHROPIC_API_KEY·필수 설정·개발 DB 계정만
```

- 줄마다 붙은 설명을 보고 값을 채웁니다. 두 파일은 깃 제외(`.gitignore`)입니다. 운영과 개발의 DB 비밀번호는 다르게 둡니다.
- 개발 파일에는 `RESEND_API_KEY`·`RESEND_WEBHOOK_SECRET`·`DISCORD_WEBHOOK_URL`·운영 DB 접속 정보를 넣지 않습니다. 개발의 `GITJOOP_PUBLIC_BASE_URL`은 `http://localhost:8081`입니다.
- 선택 항목(`#`으로 막힌 줄)은 기본값을 쓰려면 그대로 둡니다. `NAME=`처럼 빈 값으로 두면 빈 문자열이 넘어갑니다.
- DB 계정은 `POSTGRES_USER`·`POSTGRES_PASSWORD`에 적습니다. DB 컨테이너가 이 값으로 계정을 만들고, 앱은 compose가 넘기는 `DB_USERNAME`·`DB_PASSWORD`(= 이 값)로 접속합니다. 계정은 DB 볼륨을 처음 만들 때만 정해지므로 나중에 바꾸려면 DB 안에서 바꿉니다.

## 배포

```bash
deploy/deploy.sh dev    # 개발: 아무 브랜치·아무 시각
deploy/deploy.sh prod   # 운영: main 브랜치, 커밋하지 않은 변경 없음, KST 05:00~08:10 밖일 때만
```

- 이미지를 만들고 `docker compose up -d`로 바꿔 띄웁니다. 옛 앱은 SIGTERM을 받고 최대 40초(`stop_grace_period`) 안에 멈춥니다.
- `prod`는 하루 배치가 도는 05:00~08:10(KST, 양 끝 포함)에는 멈춥니다. 발송 도중 멈추면 남은 구독자가 그날 메일을 못 받기 때문입니다. 조건이 맞지 않으면 이유를 찍고 0이 아닌 값으로 끝납니다.
- `DEPLOY_NOW_KST=HH:MM`으로 시각 검사의 지금 시각을 바꿀 수 있고, `DEPLOY_DRY_RUN=1`이면 검사만 하고 빌드·배포는 하지 않습니다.
- `deploy/test.sh`는 배포 스크립트의 검사, 예제 `.env`로 만든 compose 설정 값(포트·메모리·이름·DB 로그 설정), 깃 제외를 확인합니다(Docker Compose 필요, 이미지는 만들지 않음).

## 로그 보기

```bash
docker compose -f deploy/compose.prod.yaml logs -f app     # 개발은 compose.dev.yaml
docker compose -f deploy/compose.prod.yaml ps
```

로그는 `json-file`로 컨테이너마다 `10m` × 5개까지 남습니다.

DB 로그에는 오류 문장(`ERROR:` 줄)만 남고 `DETAIL`과 실패한 SQL은 남지 않습니다. 이메일 주소가 로그에 남지 않게 하는 설정입니다(두 compose 파일의 `db` `command`).

## 개발 메일 파일

개발 앱은 메일과 운영자 알림을 보내지 않고 파일로 남깁니다. 컨테이너의 `/app/var`가 호스트의 `var/dev-outbox`에 묶여 있어 파일은 레포의 **`var/dev-outbox/mail/`** 에 생깁니다(`gitjoop.mail-send.outbox-dir` 기본값 `var/mail`). `deploy.sh dev`가 이 폴더를 미리 만들고, 앱 사용자 ID를 배포한 호스트 사용자와 맞춥니다.

## 관리 페이지 (SSH 터널)

관리 페이지는 서버의 `127.0.0.1`에만 열리므로 SSH 터널로 엽니다.

```bash
ssh -L 19090:127.0.0.1:9090 -L 19091:127.0.0.1:9091 {서버}
```

그다음 `http://localhost:19090/admin`(운영), `http://localhost:19091/admin`(개발)을 엽니다. 개발 웹은 공개하지 않으므로 `-L 18081:127.0.0.1:8081`을 더해 `http://localhost:18081`로 봅니다.
