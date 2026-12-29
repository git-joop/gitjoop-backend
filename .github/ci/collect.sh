#!/usr/bin/env bash
# 이 job에서 돈 Gradle 작업과 테스트 클래스의 목록을 build/ci/에 적는다. check job이 verify.sh로 모아 본다.
set -euo pipefail

sed 's/\x1b\[[0-9;]*m//g' build/ci/gradle.log | sed -nE 's/^> Task (:[^ ]+).*/\1/p' | sort -u > build/ci/tasks.txt

find . -path '*/build/test-results/*' -name 'TEST-*.xml' \
  | sed -E 's|^\./([^/]+)/.*/TEST-(.*)\.xml$|\1/\2|; s/\$.*//' | sort -u > build/ci/tests.txt

wc -l build/ci/tasks.txt build/ci/tests.txt
