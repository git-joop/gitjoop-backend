# 하루 배치 (스케줄러)

하루 배치와 따로 도는 작업이 언제 도는지, `local`에서 하루 배치를 한 번에 돌리는 법을 다룹니다.

- 앱이 뜨면 `batch`의 스케줄러가 10초마다 tick을 돌며 `daily_run` 상태와 현재 시각(KST)을 보고 다음 단계를 부릅니다(05:00~05:04 수집 시작, 08:00~08:04 발송). 규칙은 gitjoop-docs `design/02-architecture.md` §2.
- 하루 배치와 따로 도는 작업이 두 개 있습니다. 규칙은 같은 문서 §2.7.
  - 레포 정보 갱신: 매일 03:30 KST (`gitjoop.schedule.repo-info-cron`, 기본 `0 30 3 * * *`)
  - 레포 설명 만들기: 매일 08:30 KST (`gitjoop.schedule.repo-description-cron`, 기본 `0 30 8 * * *`). `gitjoop.describe.since`가 비어 있으면 아무것도 하지 않습니다.
- `gitjoop.schedule.enabled=false`이면 `@Scheduled` 작업(하루 배치 tick, 미인증 신청 정리, 1년 지난 문의 정리, 하루 운영 숫자, 레포 정보 갱신, 레포 설명 만들기)이 등록되지 않습니다(기본 `true`, `local` 프로필은 `false`). 앱 전체를 띄우는 테스트도 모두 끕니다.
- 간격: `gitjoop.schedule.tick-interval`(기본 `10s`), `gitjoop.schedule.pending-cleanup-interval`(기본 `1h`), `gitjoop.schedule.inquiry-cleanup-interval`(기본 `1h`, 받은 지 1년이 지난 문의를 지움), `gitjoop.schedule.ops-stat-interval`(기본 `10m`, 앱이 뜬 직후 포함: 오늘 운영 숫자 행을 만들고 활성 구독자 수를 다시 씀).

## 관리용 명령: 하루 배치를 한 번에 돌리기 (`local` 전용)

시각과 상관없이 하루 배치(수집 → 선별 → 상세 수집 → AI 분석 → 메일 준비 → 발송)를 끝까지 돕니다. 외부 연동은 `local` 가짜 빈이라 외부 요청이 없고, 07:50 마감은 꺼져 있습니다.

```bash
# 오늘(KST)
./gradlew :app:bootRun --args='--spring.profiles.active=local --run-daily-batch'
# 날짜 지정. 쉼표로 여러 날짜를 주면 차례로 돕니다(순위 변화를 보려면 연속한 날짜 2개)
./gradlew :app:bootRun --args='--spring.profiles.active=local --run-daily-batch=2026-11-27,2026-11-28'
```

- 그 날짜의 `daily_run`이 없으면 만들어서 끝까지 돌고, 중간 상태면 이어서 돌고, 이미 끝난 날(`SENT`, `MISSED` 등)은 건너뜁니다. 다시 돌리려면 DB에서 그날 행을 지웁니다.
- `local` 프로필은 스케줄러가 꺼져 있어(`application-local.yml`의 `gitjoop.schedule.enabled: false`) 하루 배치가 저절로 돌지 않습니다. 이 명령이나 관리 페이지(`http://localhost:9090/admin/runs`)로 돌립니다.
- 끝나도 앱은 계속 떠 있으니 `/archive`에서 결과를 보고, 메일(미리보기 1통)은 `var/mail`에서 봅니다.
