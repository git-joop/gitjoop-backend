#!/usr/bin/env bash
# 나눈 job들이 돌린 것을 합쳐 전체 check와 비교한다. 어느 job에도 들지 않은 작업이나 테스트 클래스가 있으면 실패한다.
# 사용법: verify.sh <job들의 목록을 받은 폴더> (레포 루트에서)
set -euo pipefail
parts=$1
work=$(mktemp -d)
export LC_ALL=C

grep -hoE '^:[^ ]+' "$parts"/*/check-dry-run.txt | sort -u > "$work/tasks-expected"
cat "$parts"/*/tasks.txt | sort -u > "$work/tasks-ran"

grep -rlE '@(Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate|ArchTest)\b' --include='*.java' -- */src \
  | grep -v '^[^/]*/src/main/' \
  | sed -E 's|^([^/]+)/src/[^/]+/java/(.*)\.java$|\1/\2|; s|/|.|2g' | sort -u > "$work/tests-expected"
cat "$parts"/*/tests.txt | sort -u > "$work/tests-ran"

failed=0
compare() {
  local label=$1 expected=$2 ran=$3 missing
  if [ ! -s "$expected" ]; then
    echo "[CI] 비교할 목록이 비었습니다($label). .github/ci/의 스크립트를 확인하세요."
    failed=1
    return
  fi
  missing=$(comm -23 "$expected" "$ran")
  if [ -n "$missing" ]; then
    echo "[CI] 어느 job에서도 돌지 않은 것이 있습니다($label). .github/workflows/ci.yml의 part 목록을 고쳐 넣으세요."
    echo "$missing" | sed 's/^/  /'
    failed=1
  else
    echo "$label $(wc -l < "$expected")개가 모두 돌았습니다."
  fi
}
compare "Gradle 작업" "$work/tasks-expected" "$work/tasks-ran"
compare "테스트 클래스" "$work/tests-expected" "$work/tests-ran"
exit "$failed"
