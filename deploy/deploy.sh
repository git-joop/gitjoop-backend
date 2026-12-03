#!/usr/bin/env bash
# 운영·개발 스택 배포 (BE-036, gitjoop-docs design/01-backend-setup.md §11.2, design/02-architecture.md §7)
#
#   deploy/deploy.sh prod   운영: main 브랜치, 커밋하지 않은 변경 없음, KST 05:00~08:10 밖일 때만
#   deploy/deploy.sh dev    개발: 아무 브랜치·아무 시각
#
# 이미지를 만들고 docker compose up -d로 바꿔 띄운다(옛 앱은 SIGTERM으로 멈춘 뒤 새 앱이 뜬다).
# 환경 변수:
#   DEPLOY_NOW_KST=HH:MM  시각 검사에 쓸 지금 시각(KST). 시험용. 없으면 실제 시각
#   DEPLOY_DRY_RUN=1      검사만 하고 빌드·배포는 하지 않음
set -euo pipefail

usage() {
  echo "사용법: $0 {prod|dev}" >&2
  exit 2
}

fail() {
  echo "배포 중단: $*" >&2
  exit 1
}

[[ $# -eq 1 ]] || usage
target="$1"
case "$target" in
  prod | dev) ;;
  *) usage ;;
esac

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

compose_file="deploy/compose.${target}.yaml"
env_file="deploy/${target}.env"

# HH:MM → 자정부터의 분
to_minutes() {
  local hh="${1%%:*}" mm="${1##*:}"
  echo $((10#$hh * 60 + 10#$mm))
}

if [[ "$target" == prod ]]; then
  branch="$(git rev-parse --abbrev-ref HEAD)"
  [[ "$branch" == main ]] || fail "운영은 main 브랜치에서만 배포합니다 (지금: ${branch})."

  if [[ -n "$(git status --porcelain)" ]]; then
    git status --short >&2
    fail "커밋하지 않은 변경이 있습니다. 커밋하거나 치운 뒤 배포합니다."
  fi

  now="${DEPLOY_NOW_KST:-$(TZ=Asia/Seoul date +%H:%M)}"
  [[ "$now" =~ ^([01][0-9]|2[0-3]):[0-5][0-9]$ ]] || fail "DEPLOY_NOW_KST는 HH:MM 형식이어야 합니다 (지금: ${now})."
  minutes="$(to_minutes "$now")"
  # 하루 배치가 도는 05:00~08:10(KST, 양 끝 포함)에는 운영을 배포하지 않는다. 발송 도중 멈추면 남은 구독자가 그날 메일을 못 받는다.
  if ((minutes >= 5 * 60 && minutes <= 8 * 60 + 10)); then
    fail "KST ${now}는 하루 배치 시간(05:00~08:10)입니다. 08:11 이후에 배포합니다."
  fi
  echo "검사 통과: main 브랜치, 커밋하지 않은 변경 없음, KST ${now}는 배치 시간 밖"
fi

[[ -f "$env_file" ]] || fail "${env_file}이 없습니다. ${env_file}.example을 복사해 값을 채웁니다."

if [[ -n "${DEPLOY_DRY_RUN:-}" ]]; then
  echo "DEPLOY_DRY_RUN: 검사만 하고 끝냅니다 (${target})."
  exit 0
fi

# 앱 사용자 ID를 호스트 사용자와 맞춘다(개발의 /app/var 바인딩 쓰기 권한). root로 돌리면 이미지 기본값(1000)을 쓴다.
if [[ "$(id -u)" != 0 ]]; then
  export APP_UID="$(id -u)"
fi

if [[ "$target" == dev ]]; then
  # Docker가 만들면 root 소유가 되어 앱 사용자가 쓰지 못하므로 미리 만든다.
  mkdir -p var/dev-outbox/mail
fi

docker compose -f "$compose_file" build
docker compose -f "$compose_file" up -d
docker compose -f "$compose_file" ps
