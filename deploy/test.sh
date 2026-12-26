#!/usr/bin/env bash
# deploy/ 파일 확인 (BE-036 수용 기준). 레포 루트에서 deploy/test.sh 로 돌린다.
#   1) deploy.sh prod 검사: main 아님·커밋하지 않은 변경·05:00~08:10이면 멈추고, 08:11이면 통과
#   2) 예제 .env를 복사한 상태에서 두 compose 파일의 config 성공, 포트·메모리·이름·DB 로그 설정 값,
#      작은따옴표로 감싼 보내는 주소가 그대로 넘어가는지 (docker compose 필요)
#   3) deploy/prod.env·dev.env가 깃 제외인지
# 이미지 빌드와 개발 스택 띄우기는 오래 걸려 여기서 하지 않는다(README "운영·개발 컨테이너"의 확인 방법).
set -uo pipefail

deploy_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(dirname "$deploy_dir")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

pass() { echo "  ok   $*"; }
bad() { echo "  FAIL $*"; failures=$((failures + 1)); }

# 기대: 종료 코드가 0이 아니고 출력에 문구가 있음
expect_stop() {
  local name="$1" pattern="$2"; shift 2
  local out code
  out="$("$@" 2>&1)"; code=$?
  if [[ $code -ne 0 && "$out" == *"$pattern"* ]]; then pass "$name → 멈춤: $(head -n 1 <<<"$out")"
  else bad "$name (종료 코드 $code): $out"; fi
}

# 기대: 종료 코드 0이고 출력에 문구가 있음
expect_pass() {
  local name="$1" pattern="$2"; shift 2
  local out code
  out="$("$@" 2>&1)"; code=$?
  if [[ $code -eq 0 && "$out" == *"$pattern"* ]]; then pass "$name → 통과"
  else bad "$name (종료 코드 $code): $out"; fi
}

echo "1) deploy.sh prod 검사"
repo="$work/repo"
mkdir -p "$repo/deploy"
cp "$deploy_dir/deploy.sh" "$repo/deploy/"
cp "$repo_root/.gitignore" "$repo/"
: >"$repo/deploy/prod.env"
git -C "$repo" init -q -b main
git -C "$repo" -c user.name=test -c user.email=test@example.com add -A
git -C "$repo" -c user.name=test -c user.email=test@example.com commit -q -m init
run() { (cd "$repo" && env DEPLOY_DRY_RUN=1 "$@" deploy/deploy.sh prod); }

expect_pass "main·변경 없음·08:11" "검사 통과" run DEPLOY_NOW_KST=08:11
expect_pass "04:59" "검사 통과" run DEPLOY_NOW_KST=04:59
expect_stop "06:30" "05:00~08:10" run DEPLOY_NOW_KST=06:30
expect_stop "05:00" "05:00~08:10" run DEPLOY_NOW_KST=05:00
expect_stop "08:10" "05:00~08:10" run DEPLOY_NOW_KST=08:10
expect_stop "시각 형식 오류(8:11)" "HH:MM" run DEPLOY_NOW_KST=8:11
git -C "$repo" switch -q -c feature
expect_stop "main이 아님" "main 브랜치" run DEPLOY_NOW_KST=08:11
git -C "$repo" switch -q main
echo change >>"$repo/.gitignore"
expect_stop "커밋하지 않은 변경" "커밋하지 않은 변경" run DEPLOY_NOW_KST=08:11
git -C "$repo" checkout -q -- .gitignore
expect_stop "인자 없음" "사용법" bash -c "cd '$repo' && deploy/deploy.sh"

echo "2) compose 파일"
if ! docker compose version >/dev/null 2>&1; then
  bad "docker compose가 없어 확인하지 못함"
else
  mkdir -p "$work/compose"
  cp "$deploy_dir"/compose.*.yaml "$work/compose/"
  cp "$deploy_dir/prod.env.example" "$work/compose/prod.env"
  cp "$deploy_dir/dev.env.example" "$work/compose/dev.env"
  for t in prod dev; do
    if docker compose -f "$work/compose/compose.$t.yaml" config --format json >"$work/$t.json" 2>"$work/$t.err"; then
      pass "예제 .env로 compose.$t.yaml config 성공"
    else
      bad "compose.$t.yaml config 실패: $(cat "$work/$t.err")"
    fi
  done
  # 보내는 주소 운영 값: 작은따옴표는 벗겨지고 큰따옴표·괄호는 그대로 넘어가야 한다 (BE-094)
  from_expected='"줍더지 (깃줍)" <noreply@gitjoop.com>'
  mkdir -p "$work/compose-from"
  cp "$deploy_dir/compose.prod.yaml" "$work/compose-from/"
  sed "s|^GITJOOP_FROM_ADDRESS=.*|GITJOOP_FROM_ADDRESS='$from_expected'|" "$deploy_dir/prod.env.example" >"$work/compose-from/prod.env"
  if docker compose -f "$work/compose-from/compose.prod.yaml" config --format json >"$work/from.json" 2>"$work/from.err"; then
    from_got="$(python3 -I -c 'import json, sys; print(json.load(open(sys.argv[1]))["services"]["app"]["environment"].get("GITJOOP_FROM_ADDRESS"))' "$work/from.json")"
    if [[ "$from_got" == "$from_expected" ]]; then pass "작은따옴표로 감싼 보내는 주소가 $from_got 로 넘어감"
    else bad "보내는 주소 값이 다름: [$from_got]"; fi
  else
    bad "보내는 주소를 넣은 prod.env로 compose.prod.yaml config 실패: $(cat "$work/from.err")"
  fi
  if out="$(python3 -I - "$work/prod.json" "$work/dev.json" <<'PY'
import json, sys

prod, dev = (json.load(open(p)) for p in sys.argv[1:3])
errors = []

def check(cond, msg):
    if not cond:
        errors.append(msg)

MiB = 1024 * 1024
# design/01-backend-setup.md §11.2 포트, §11.3 메모리·oom_score_adj
expected = {
    "prod": (prod, "gitjoop-prod", "gitjoop-prod-db", {"8080": 8080, "9090": 9090},
             {"app": (1536 * MiB, -500), "db": (1024 * MiB, -500)}),
    "dev": (dev, "gitjoop-dev", "gitjoop-dev-db", {"8081": 8080, "9091": 9090},
            {"app": (1024 * MiB, 500), "db": (512 * MiB, 500)}),
}
db_command = ["postgres", "-c", "log_error_verbosity=terse", "-c", "log_min_error_statement=panic"]
for env, (c, project, volume, ports, memory) in expected.items():
    check(c["name"] == project, f"{env}: 프로젝트 이름 {c['name']}")
    vols = [v.get("name") for v in c.get("volumes", {}).values()]
    check(vols == [volume], f"{env}: DB 볼륨 {vols}")
    db_mounts = [m["source"] for m in c["services"]["db"].get("volumes", []) if m["type"] == "volume"]
    check(db_mounts and all(c["volumes"][s]["name"] == volume for s in db_mounts), f"{env}: db가 {volume}을 쓰지 않음")
    check("ports" not in c["services"]["db"], f"{env}: db에 ports가 있음")
    for svc in c["services"].values():
        for p in svc.get("ports", []):
            check(p.get("host_ip") == "127.0.0.1", f"{env}: 127.0.0.1이 아닌 포트 {p}")
    got = {p["published"]: p["target"] for p in c["services"]["app"].get("ports", [])}
    check(got == ports, f"{env}: app 포트 {got}")
    for name, (limit, oom) in memory.items():
        s = c["services"][name]
        check(int(s.get("mem_limit", 0)) == limit, f"{env}/{name}: mem_limit {s.get('mem_limit')}")
        check(int(s.get("memswap_limit", 0)) == limit, f"{env}/{name}: memswap_limit {s.get('memswap_limit')}")
        check(s.get("oom_score_adj") == oom, f"{env}/{name}: oom_score_adj {s.get('oom_score_adj')}")
        check(s.get("restart") == "unless-stopped", f"{env}/{name}: restart {s.get('restart')}")
        log = s.get("logging", {})
        check(log.get("driver") == "json-file" and log.get("options") == {"max-size": "10m", "max-file": "5"},
              f"{env}/{name}: logging {log}")
    app = c["services"]["app"]
    env_vars = app.get("environment", {})
    check(env_vars.get("DB_URL") == "jdbc:postgresql://db:5432/gitjoop", f"{env}: DB_URL {env_vars.get('DB_URL')}")
    check(env_vars.get("GITJOOP_ADMIN_ADDRESS") == "0.0.0.0", f"{env}: GITJOOP_ADMIN_ADDRESS")
    check(app.get("stop_grace_period") == "40s", f"{env}: stop_grace_period {app.get('stop_grace_period')}")
    check(c["services"]["db"]["image"] == "postgres:18", f"{env}: db 이미지")
    # design/02-architecture.md §4.3 "DB 로그": 오류의 DETAIL과 실패한 SQL(이메일 주소가 들 수 있음)을 남기지 않는다
    check(c["services"]["db"].get("command") == db_command, f"{env}: db command {c['services']['db'].get('command')}")

check(prod["services"]["app"]["environment"].get("SPRING_PROFILES_ACTIVE") is None, "prod: 프로필이 켜져 있음")
check(dev["services"]["app"]["environment"].get("SPRING_PROFILES_ACTIVE") == "dev", "dev: SPRING_PROFILES_ACTIVE")
# design/01-backend-setup.md §5.5 "정한 것 3": 외부 연동 확인은 운영 앱만 켠다
check(prod["services"]["app"]["environment"].get("GITJOOP_INTEGRATIONCHECK_ENABLED") == "true",
      f"prod: GITJOOP_INTEGRATIONCHECK_ENABLED {prod['services']['app']['environment'].get('GITJOOP_INTEGRATIONCHECK_ENABLED')}")
check("GITJOOP_INTEGRATIONCHECK_ENABLED" not in dev["services"]["app"]["environment"],
      f"dev: GITJOOP_INTEGRATIONCHECK_ENABLED {dev['services']['app']['environment'].get('GITJOOP_INTEGRATIONCHECK_ENABLED')}")
binds = [(m["source"], m["target"]) for m in dev["services"]["app"].get("volumes", []) if m["type"] == "bind"]
check(len(binds) == 1 and binds[0][0].endswith("/var/dev-outbox") and binds[0][1] == "/app/var", f"dev: /app/var 바인딩 {binds}")
check(not prod["services"]["app"].get("volumes"), "prod: app에 볼륨이 있음")
print("\n".join(errors))
sys.exit(1 if errors else 0)
PY
)"; then
    pass "모든 ports가 127.0.0.1:, 포트·메모리·oom_score_adj·이름·볼륨이 §11.2·§11.3과 같음, db에 ports 없음, db command가 §4.3과 같음, 외부 연동 확인은 운영만 true"
  else
    bad "compose 값: $out"
  fi
fi

echo "3) 예제 .env와 깃 제외"
for f in RESEND_API_KEY RESEND_WEBHOOK_SECRET DISCORD_WEBHOOK_URL GITJOOP_MAILSEND_OUTBOXDIR; do
  if grep -qE "^#? *${f}=" "$deploy_dir/dev.env.example"; then bad "dev.env.example에 $f가 있음"; else pass "dev.env.example에 $f 없음"; fi
done
for f in "$deploy_dir"/*.env.example; do
  if grep -vE '^(#|$)' "$f" | grep -qvE '^[A-Z0-9_]+=$'; then bad "$(basename "$f")에 값이 있는 줄이 있음"; else pass "$(basename "$f")는 이름만 있음"; fi
done
for f in deploy/prod.env deploy/dev.env; do
  if git -C "$repo_root" check-ignore -q "$f"; then pass "$f는 깃 제외"; else bad "$f가 깃 제외가 아님"; fi
done

echo
if [[ $failures -eq 0 ]]; then echo "모두 통과"; else echo "실패 ${failures}건"; exit 1; fi
