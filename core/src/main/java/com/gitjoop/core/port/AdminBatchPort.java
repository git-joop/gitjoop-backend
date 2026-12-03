package com.gitjoop.core.port;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/**
 * 관리 페이지가 배치를 부르는 자리 (02-architecture.md §6.5 "실행", F-037~F-039). {@code web}은 이 인터페이스만 보고
 * 구현은 {@code batch}에 둔다(BE-040). 결과는 enum으로 돌려주고 컨트롤러가 {@code AdminNotice}로 바꾼다.
 *
 * <p><b>날짜 잠금.</b> {@code DailyBatchRunner}가 "지금 단계를 돌리는 날짜" 집합을 메모리에 둔다. 정기 배치, 관리용 명령·관리
 * 실행({@code runDay}), 다시 분석은 그 날짜를 먼저 잡아야 돌고 끝나면 놓는다. 잠금은 잡은 쪽(정기 배치·관리 배치 실행·다시
 * 분석)을 함께 기억하고, 08:05 {@code SEND_MISSED}는 오늘 날짜를 관리 배치 실행이 잡고 있을 때만 하지 않는다.
 */
public interface AdminBatchPort {

    /**
     * 그날 하루 배치(수집부터 발송까지, 시각 규칙 없이)를 관리 실행 전용 스레드 1개에서 시작하고 바로 돌아온다 (F-037).
     * <ul>
     *   <li>오늘(KST) 이후 날짜 → {@link BatchStartResult#FUTURE_DATE}.</li>
     *   <li>그날 행이 {@code SENT}·{@code SENDING} → {@link BatchStartResult#ALREADY_SENT}.</li>
     *   <li>관리 실행이 이미 하나 돌고 있으면 같은 날짜는 {@link BatchStartResult#ALREADY_RUNNING}, 다른 날짜는
     *       {@link BatchStartResult#OTHER_DATE_RUNNING}(관리 실행은 앱 전체에서 한 번에 하나). 그날 날짜를 잡지 못하면
     *       (정기 배치·다시 분석이 도는 중) {@link BatchStartResult#ALREADY_RUNNING}.</li>
     *   <li>통과하면 요청 스레드에서 날짜를 잡고, 그날 행이 {@code COLLECT_FAILED}·{@code MISSED}·{@code SEND_MISSED}면
     *       "끝난 날 다시 열기"(상태를 {@code COLLECTING}으로, 실패 스냅샷 지움, {@code preview} 비움)를 한 뒤 실행을 맡기고
     *       {@link BatchStartResult#STARTED}. 실행이 끝나거나 예외가 나면 날짜를 놓는다.</li>
     *   <li>07:50 마감은 보지 않는다. 발송은 F-006·F-007 그대로(미리보기면 운영자에게만, 구독자는 하루 1통).</li>
     * </ul>
     * 실행 확인(운영·미리보기 모드 꺼짐)은 이 메서드를 부르기 전에 컨트롤러가 한다.
     */
    BatchStartResult startDailyBatch(LocalDate date);

    /** 지금 단계를 돌리는 날짜(정기 배치·관리 실행·다시 분석 모두). 돌고 있는 것이 없으면 빈 집합. */
    Set<LocalDate> runningDates();

    /**
     * 그날 그 레포(이름은 대소문자 무시)를 AI로 다시 분석하고 끝날 때까지 기다린다 (F-038).
     * <ul>
     *   <li>그날 그 레포의 소개 행이 없으면 {@link ReanalyzeResult#NOT_FOUND}.</li>
     *   <li>그날 상태가 {@code SENT}·{@code SEND_MISSED}가 아니면 {@link ReanalyzeResult#NOT_ALLOWED_STATUS}.</li>
     *   <li>그날 상세 수집이 실패했으면 {@link ReanalyzeResult#NO_DETAIL}.</li>
     *   <li>그날 날짜를 잡지 못하면 {@link ReanalyzeResult#BATCH_RUNNING}.</li>
     *   <li>그날 누적 비용이 하루 한도를 넘었으면(같으면 넘지 않음) {@link ReanalyzeResult#COST_LIMIT}이고 AI를 부르지 않는다.</li>
     *   <li>통과하면 A4와 같은 입력으로 마감 없이 AI를 1번 부른다(재요청 없음). 성공하면 AI 글·근거를 바꾸고 분량(최종 분량이
     *       있으면 그것도)을 전체 소개로, 짧은 소개 사유를 비우고, {@code ai_raw_output}을 바꾸고 {@code ai_failure_reason}을
     *       비운다 → {@link ReanalyzeResult#DONE}. 실패(호출 오류·{@code refusal}·{@code max_tokens}·읽을 수 없음)하면 소개 내용과
     *       분량은 그대로 두고 {@code ai_raw_output}(응답이 왔을 때)·{@code ai_failure_reason}만 바꾼다 →
     *       {@link ReanalyzeResult#AI_FAILED}. 응답이 왔으면 성공·실패 모두 비용을 그 행 비용에 더한다.</li>
     *   <li>운영자 알림은 보내지 않는다. 이미 보낸 메일과 {@code daily_run}의 제목·미리보기 문구는 바꾸지 않는다.</li>
     * </ul>
     */
    ReanalyzeResult reanalyze(LocalDate date, String fullName);

    /**
     * 그날 메일을 지금 다시 조립해 운영자 주소에만 1통 보내고 끝날 때까지 기다린다 (F-039).
     * 그날 행이 없으면 {@link PreviewResendResult#NOT_FOUND}, {@code daily_run.subject}가 없으면
     * {@link PreviewResendResult#NOT_PREPARED}, 보내다 예외가 나면 {@link PreviewResendResult#FAILED}(로그에 주소 없음),
     * 보냈으면 {@link PreviewResendResult#SENT}. 구독자에게는 가지 않고 {@code delivery} 행도 만들지 않는다.
     */
    PreviewResendResult resendPreview(LocalDate date);

    /**
     * 그날 그 레포(이름은 대소문자 무시)에 AI 분석 단계와 같은 방법({@code AnalysisInputLoader} + {@code AnalysisPrompt},
     * 지금 설정값)으로 다시 만든 시스템·사용자 프롬프트 (A4, F-036). 그날 소개 행이 없거나 상세 수집이 실패했으면 빈 값.
     */
    Optional<AdminPrompt> analysisInput(LocalDate date, String fullName);
}
