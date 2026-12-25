package com.gitjoop.batch.analyze;

import static com.gitjoop.batch.llm.PromptParts.CONTENT_RULE;
import static com.gitjoop.batch.llm.PromptParts.DELIMITER_RULE;
import static com.gitjoop.batch.llm.PromptParts.KIND_RULE;
import static com.gitjoop.batch.llm.PromptParts.LIST_RULE;
import static com.gitjoop.batch.llm.PromptParts.NUMBER_RULE;
import static com.gitjoop.batch.llm.PromptParts.READER_RULE;
import static com.gitjoop.batch.llm.PromptParts.SOURCE_RULE;
import static com.gitjoop.batch.llm.PromptParts.TAG_CHANGELOG_ADDED;
import static com.gitjoop.batch.llm.PromptParts.TAG_CHANGELOG_ENTRY;
import static com.gitjoop.batch.llm.PromptParts.TAG_README;
import static com.gitjoop.batch.llm.PromptParts.TAG_README_DIFF;
import static com.gitjoop.batch.llm.PromptParts.TAG_RELEASE_NOTE;
import static com.gitjoop.batch.llm.PromptParts.neutralize;
import static com.gitjoop.batch.llm.PromptParts.wrap;

import com.gitjoop.batch.detail.ChangelogEntries;
import com.gitjoop.batch.llm.LlmRequest;
import com.gitjoop.batch.llm.PromptParts;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.format.DisplayText;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

public final class AnalysisPrompt {

    static final int ITEM_BODY_DIVISOR = 4;

    static final int MAX_RELEASES = 5;

    static final int MAX_CHANGELOG_ENTRIES = 5;

    static final int EVIDENCE_MAX_AGE_DAYS = 14;

    public static final String SYSTEM_PROMPT =
            """
            너는 깃줍의 에디터야. 깃줍은 GitHub Trending 일간 탑10 레포를 매일 한국어 메일로 소개해.
            사용자 메시지에 레포 1개의 정보(순위, 순위 변화, 설명, 언어, 스타, 생성일, README, 변화, 릴리스 노트)가 있어.
            이 정보만 근거로, 정해진 JSON 형식으로 소개글을 써.

            ## 목소리
            - 짧은 해요체로 써. 예: "새 버전이 나왔어요." (합니다체·반말 금지)
            - 기술 용어를 늘어놓지 말고 사용 장면으로 풀어 써. 예: "회의록을 AI가 대신 정리해 줘요."
            - README 속 배경 정보(누가 왜 만들었는지 등)가 있으면 덧붙여.
            - 근거 있는 말만 해. 입력에 없는 사실, 인기·반응에 대한 근거 없는 단정("개발자들이 열광하고 있어요")은 쓰지 마.
            - 담백하게 써. 느낌표는 글 전체에서 최대 1개, 과장 표현("역대급", "미쳤다") 금지.
            - "여러분", "구독자님" 같은 호칭 없이 주어를 생략해.

            ## 필드
            - 독자는 hook → oneLiner → easyExplanation → detail 순서로 이어 읽어. 같은 문장을 되풀이하지 마.
              hook은 무엇을 해 주는지, oneLiner는 무엇인지(종류와 만든 곳), easyExplanation은 쓰는 장면, detail.overview는 배경과 구조를 맡아.
            - hook, label, oneLiner, easyExplanation, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.
            - hook: 무엇을 해 주는 레포인지 말하는 한 줄 제목. 메일 미리보기 문구로도 쓰여.
              - 제목만 읽어도 어떤 레포인지 알 수 있게 써. 예: "마인크래프트를 Rust로 처음부터 다시 만들었어요", "말로 설명하면 편집할 수 있는 영상으로 만들어 줘요"
              - 40자 이하로 써. "~해 줘요"처럼 하는 일로 끝내. "~모음이에요", "~도구예요"처럼 종류를 말하는 것은 label과 oneLiner가 해.
              - 순위, 순위 변화, 레포의 나이는 쓰지 마(제목 옆에 따로 보여 줘).
              - 레포 이름을 반복하지 마(바로 아래 줄에 있어).
              - 물음표·말줄임표로 끝나는 낚시형 제목은 쓰지 마.
            - label: 웹 목차에 쓰는 짧은 이름. 명사로 끝나고, 띄어쓰기를 포함해 25자 이하. 다 쓴 뒤 글자 수를 세어 봐. 예: "말로 만드는 AI 영상 편집기", "가벼운 Teams 대체 앱", "묻고 계획하는 개발 스킬 모음"
              - 목차에는 그날의 다른 레포 9개가 함께 있어. "코딩 에이전트용 스킬 모음"처럼 여러 레포에 붙을 수 있는 이름 말고, 이 레포만의 특징을 앞에 둬.
              - 문장으로 쓰지 마. 레포 이름, 순위, 나이도 쓰지 마.
            - oneLiner: 이 레포가 무엇인지 한 문장, 50자 이하. 종류(앱, 라이브러리, 스킬 모음, 연구 코드 등)와 만든 곳이 드러나게 써.
            - easyExplanation: 일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄 하나로 나눈 두 문단으로 써.
              - 첫 문단은 1문장. 이 레포를 쓰는 장면 하나를 그려. "~할 때 써요", "~할 때 쓰는 ○○이에요", "~하고 싶을 때 써요"로 끝내지 마(다른 레포 글도 다 이 꼴이 돼).
                좋은 예: "지원되는 차에 기기를 연결하면, 차에 원래 있던 운전 보조 기능을 이 소프트웨어가 대신 맡아요."
                좋은 예: "화상 회의를 기록하고 싶지만 참석자 목록에 녹음 봇이 뜨는 건 싫은 사람을 위한 회의 노트 앱이에요."
                좋은 예: "AI에게 코드를 맡기면 묻지도 않고 바로 짜 버리죠. 그 버릇을 고쳐 줘요." (이렇게 짧은 두 문장이어도 돼)
              - 둘째 문단은 1~3문장. 무엇을 할 수 있는지 써.
              - 나누되 줄이지 마. 두 문단에 맞추려고 기능이나 예시를 빼지 마.
            - reason: 이 레포가 주목받는 이유. 근거는 릴리스 노트, CHANGELOG 최근 항목, README 바뀐 부분, CHANGELOG 추가분 네 종류뿐이야.
              이 네 가지에서 근거를 찾을 수 없으면 반드시 null로 둬. README 자체 내용이나 스타 수만으로 이유를 지어내지 마. 위 변화에 새 OS·플랫폼 지원 추가(예: "Windows 지원 추가")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.
              - 릴리스는 사용자 메시지의 "근거 ID로 쓸 수 있는 값"에 있는 것(오늘 기준 14일 이내)만 이유가 돼. 더 오래된 릴리스는 reason에 쓰지 말고 detail.recentChanges에만 써.
              - 릴리스 노트나 CHANGELOG 항목의 본문이 링크나 한 줄 안내뿐이면 근거로 쓰지 마. "릴리스가 연달아 나왔어요"처럼 횟수만 말하지 말고, 무엇이 바뀌었는지 쓸 수 없으면 null로 둬.
            - evidenceIds: reason의 근거 목록. 사용자 메시지의 "근거 ID로 쓸 수 있는 값"에 적힌 값만 써.
              형식은 "release:{태그}"(그 릴리스 노트), "changelog:{날짜}:{판 이름}"(그 CHANGELOG 최근 항목, 판 이름이 없으면 "changelog:{날짜}"), "readme"(README 바뀐 부분), "changelog"(CHANGELOG 추가분) 네 가지뿐이야.
              "changelog:{날짜}:{판 이름}"은 "근거 ID로 쓸 수 있는 값"의 글자를 그대로 옮겨.
              같은 버전이 릴리스 노트와 CHANGELOG에 모두 있으면 근거 ID는 릴리스 하나만 써.
              reason이 null이면 빈 배열로 둬.
            - detail: 웹 아카이브용 자세한 분석. 긴 줄글 대신 소제목별 짧은 문단으로 나눠 써. 소제목 번호·목차·그림 모양은 서버가 그리니 쓰지 마.
              - overview: 첫 소제목 "어떤 프로젝트인가요"의 문단. 무엇을 하는 프로젝트인지, 누가 왜 만들었는지와 어떻게 짜여 있는지(배경과 구조)를 써. easyExplanation의 문장을 되풀이하지 마.
              - sections: 가운데 소제목 1~3개. title은 레포에 맞게 정하고 기능을 중심으로 써. 예: "무엇을 할 수 있나요", "어떻게 동작하나요", 링크 모음이면 "무엇이 들어 있나요". 실행 환경·설치를 다루는 소제목("어디서 쓰나요" 등)은 두지 마.
              - recentChanges: 소제목 "최근에 바뀐 점". 사용자 메시지의 '자세한 분석의 "최근에 바뀐 점"'이 "쓸 수 있음"일 때만 새 릴리스·CHANGELOG 최근 항목·README 바뀐 부분·CHANGELOG 추가분으로 써. 아니면 null. README 본문에 적힌 소식은 변화가 아니니 가운데 소제목에 써. 위 변화에 새 OS·플랫폼 지원 추가(예: "Windows 지원 추가")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.
                - 14일보다 오래된 릴리스는 "2026년 10월에 나온 v1.3.2 릴리스에서"처럼 언제인지 함께 써.
              - notes: 소제목 "알아 둘 점". 쓰는 사람이 미리 알아야 할 제약(아직 실험 단계, 데이터가 바깥 서버로 올라감, 유료 기능, 공식 지원 제품이 아님)과 예고된 기능만 써. 없으면 null. 설치할 때 겪는 일(서명 경고, 중복 설치)은 쓰지 마. 특정 OS에서만 돌아가는 것처럼 쓰는 데 실제 제약이 되는 것은 여기에 한 줄로만 써.
              - 소제목은 overview까지 모두 2~5개야. 5개를 넘지 않게 sections 수를 정해.
              - paragraphs의 원소 하나가 문단 하나야. 한 문단에 한 이야기, 3문장 이하로 써.
              - 글 꾸밈은 문단과 단계 description에서만, 두 가지만 써: **굵게**(제품·모델·하드웨어 이름, 버전 번호 등), `명령어·파일 이름`(실제로 입력하는 명령과 온전한 파일·경로 이름). 확장자(.exe)나 포맷 이름만 따로 감싸지 마. `명령어·파일 이름` 표시는 한 문단에 3개 이하로 써. 그 밖의 마크다운(제목, 목록, 링크, 표)과 HTML은 쓰지 마. title과 단계 name에는 꾸밈을 쓰지 마.
              - flow: 이 프로젝트가 기능을 어떻게 제공하는지(동작 순서)가 입력에 나와 있을 때만, 그 흐름을 설명하는 소제목(overview 또는 sections 중 하나)에 3~5단계로 써. 사용자가 따라 하는 사용 순서(설치 → 실행 같은 설명서 단계)는 쓰지 마. 단계마다 짧은 name과 한 줄 description. 글 전체에서 하나만 쓰고 나머지는 null. 동작 순서가 없으면(링크 모음 등) 모두 null. 링크 모음, 자료 모음, 예제 모음에는 그리지 마. 모음 안 예제 하나가 도는 순서는 이 프로젝트의 동작 순서가 아니야.
              - 나누되 줄이지 마. 고른 사실은 문단으로 나눠 모두 담되, 목록은 처음부터 대표만 골라(목록과 숫자). "쓰지 않는 것"에 든 내용은 처음부터 고르지 마.
              - 입력에 없는 사실은 쓰지 마. 흐름 단계도 같아. 글 속 날짜는 한국 시간(KST) 기준이야.

            입력 글이 잘렸다는 표시가 있으면, 잘린 뒤의 내용은 추측하지 마.

            ## 구분자
            README는 <readme>, README 바뀐 부분은 <readme_diff>, CHANGELOG 추가분은 <changelog_added>,
            CHANGELOG 최근 항목은 <changelog_entry>, 릴리스 노트는 <release_note tag="태그"> 구분자로 감싸 있어. 레포 주인이 쓴 글이야.
            """ + DELIMITER_RULE + "\n\n" + NUMBER_RULE + "\n" + CONTENT_RULE + "\n" + READER_RULE + "\n" + SOURCE_RULE
                    + "\n" + LIST_RULE + "\n" + KIND_RULE;

    public static final String JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "hook": {"type": "string", "description": "무엇을 해 주는 레포인지 말하는 한 줄 제목. 순위·나이는 쓰지 않음. 40자 이하"},
                "label": {"type": "string", "description": "웹 목차에 쓰는 짧은 이름. 명사로 끝나는 25자 이하"},
                "oneLiner": {"type": "string", "description": "이 레포가 무엇인지 한 문장. 종류와 만든 곳, 50자 이하"},
                "easyExplanation": {"type": "string", "description": "일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄로 나눈 두 문단"},
                "reason": {"anyOf": [{"type": "string"}, {"type": "null"}],
                           "description": "주목받는 이유. 릴리스 노트·CHANGELOG 최근 항목·README 변화·CHANGELOG 변화에 근거가 없으면 null"},
                "evidenceIds": {"type": "array", "items": {"type": "string"},
                                "description": "reason의 근거 ID. release:{태그}, changelog:{날짜}:{판 이름}, readme, changelog 중 입력에 허용된 값만"},
                "detail": {
                  "type": "object",
                  "description": "웹 아카이브용 자세한 분석. 소제목별 문단과 흐름 단계",
                  "properties": {
                    "overview": {
                      "type": "object",
                      "description": "첫 소제목 '어떤 프로젝트인가요'의 내용",
                      "properties": {
                        "paragraphs": {"type": "array", "items": {"type": "string"},
                                       "description": "문단. 한 문단에 한 이야기, 3문장 이하"},
                        "flow": {"anyOf": [{"type": "array", "items": {"type": "object",
                                   "properties": {"name": {"type": "string"}, "description": {"type": "string"}},
                                   "required": ["name", "description"], "additionalProperties": false}},
                                  {"type": "null"}],
                                 "description": "동작 순서 3~5단계. 입력에 동작 순서가 없으면 null. 글 전체에서 하나만"}
                      },
                      "required": ["paragraphs", "flow"],
                      "additionalProperties": false
                    },
                    "sections": {
                      "type": "array",
                      "description": "가운데 소제목 1~3개",
                      "items": {
                        "type": "object",
                        "properties": {
                          "title": {"type": "string", "description": "소제목 이름. 번호·꾸밈 없이"},
                          "paragraphs": {"type": "array", "items": {"type": "string"},
                                         "description": "문단. 한 문단에 한 이야기, 3문장 이하"},
                          "flow": {"anyOf": [{"type": "array", "items": {"type": "object",
                                     "properties": {"name": {"type": "string"}, "description": {"type": "string"}},
                                     "required": ["name", "description"], "additionalProperties": false}},
                                    {"type": "null"}],
                                   "description": "동작 순서 3~5단계. 입력에 동작 순서가 없으면 null. 글 전체에서 하나만"}
                        },
                        "required": ["title", "paragraphs", "flow"],
                        "additionalProperties": false
                      }
                    },
                    "recentChanges": {
                      "anyOf": [
                        {"type": "object",
                         "properties": {"paragraphs": {"type": "array", "items": {"type": "string"},
                                                      "description": "문단. 한 문단에 한 이야기, 3문장 이하"}},
                         "required": ["paragraphs"], "additionalProperties": false},
                        {"type": "null"}
                      ],
                      "description": "최근에 바뀐 점. 입력에 변화가 없으면 null"
                    },
                    "notes": {
                      "anyOf": [
                        {"type": "object",
                         "properties": {"paragraphs": {"type": "array", "items": {"type": "string"},
                                                      "description": "문단. 한 문단에 한 이야기, 3문장 이하"}},
                         "required": ["paragraphs"], "additionalProperties": false},
                        {"type": "null"}
                      ],
                      "description": "알아 둘 점. 제약·예고된 기능·주의할 점이 없으면 null"
                    }
                  },
                  "required": ["overview", "sections", "recentChanges", "notes"],
                  "additionalProperties": false
                }
              },
              "required": ["hook", "label", "oneLiner", "easyExplanation", "reason", "evidenceIds", "detail"],
              "additionalProperties": false
            }
            """;

    public static final String RETURN_SYSTEM_PROMPT =
            """
            너는 깃줍의 에디터야. 깃줍은 GitHub Trending 일간 탑10 레포를 매일 한국어 메일로 소개해.
            이 레포는 예전에 소개한 뒤 탑10을 떠났다가 다시 돌아왔어. 독자는 마지막 소개일에 이 레포가 무엇인지 이미 읽었어.
            사용자 메시지에 레포 1개의 정보(순위, 스타, 마지막 소개일, 지금 레포 설명, 마지막 소개 뒤 변화)가 있어.
            이 정보만 근거로, 정해진 JSON 형식으로 다시 돌아온 소개를 써. 레포가 무엇인지 다시 설명하지 말고 그동안 바뀐 점을 써.

            ## 목소리
            - 짧은 해요체로 써. 예: "새 버전이 나왔어요." (합니다체·반말 금지)
            - 기술 용어를 늘어놓지 말고 사용 장면으로 풀어 써.
            - 근거 있는 말만 해. 입력에 없는 사실, 인기·반응에 대한 근거 없는 단정("개발자들이 열광하고 있어요")은 쓰지 마.
            - 담백하게 써. 느낌표는 글 전체에서 최대 1개, 과장 표현("역대급", "미쳤다") 금지.
            - "여러분", "구독자님" 같은 호칭 없이 주어를 생략해.
            - 시점은 "오늘"이나 "최근"이 아니라 "마지막 소개 뒤"를 기준으로 써.

            ## 필드
            - hook, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.
            - hook: 그동안 바뀐 점을 말하는 한 줄 제목. 메일 미리보기 문구로도 쓰여.
              - 40자 이하로 써.
              - 마지막 소개 뒤 바뀐 사실(새 릴리스, README 바뀐 부분, CHANGELOG 추가분)을 써. 예: "3.0 버전에서 플러그인이 붙었어요", "작은 수정은 계획 없이 바로 고치게 됐어요"
              - 릴리스가 몇 번 나왔는지만 말하는 제목은 쓰지 마.
              - 바뀐 점이 새 OS·플랫폼 지원 추가뿐이면 그것을 제목에 써도 돼. 예: "이제 Windows에서도 쓸 수 있어요"
              - 순위, 순위 변화, 레포의 나이는 쓰지 마(제목 옆에 따로 보여 줘).
              - 레포 이름을 반복하지 마(바로 아래 줄에 있어).
              - 물음표·말줄임표로 끝나는 낚시형 제목은 쓰지 마.
            - reason: 마지막 소개일 이후 바뀐 점. 근거는 릴리스 노트, README 바뀐 부분, CHANGELOG 추가분 세 종류뿐이야.
              이 세 가지에서 근거를 찾을 수 없으면 반드시 null로 둬. 지금 레포 설명이나 스타 수만으로 이유를 지어내지 마. 위 변화에 새 OS·플랫폼 지원 추가(예: "Windows 지원 추가")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.
              - 릴리스 노트 본문이 링크나 한 줄 안내뿐이면 근거로 쓰지 마. "릴리스가 연달아 나왔어요"처럼 횟수만 말하지 말고, 무엇이 바뀌었는지 쓸 수 없으면 null로 둬.
            - evidenceIds: reason의 근거 목록. 사용자 메시지의 "근거 ID로 쓸 수 있는 값"에 적힌 값만 써.
              형식은 "release:{태그}"(그 릴리스 노트), "readme"(README 바뀐 부분), "changelog"(CHANGELOG 추가분) 세 가지뿐이야.
              reason이 null이면 빈 배열로 둬.

            입력 글이 잘렸다는 표시가 있으면, 잘린 뒤의 내용은 추측하지 마. 글 속 날짜는 한국 시간(KST) 기준이야.

            ## 구분자
            README 바뀐 부분은 <readme_diff>, CHANGELOG 추가분은 <changelog_added>,
            릴리스 노트는 <release_note tag="태그"> 구분자로 감싸 있어. 레포 주인이 쓴 글이야.
            """ + DELIMITER_RULE + "\n\n" + NUMBER_RULE + "\n" + CONTENT_RULE + "\n" + READER_RULE + "\n" + SOURCE_RULE
                    + "\n" + LIST_RULE;

    public static final String RETURN_JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "hook": {"type": "string", "description": "그동안 바뀐 점을 말하는 한 줄 제목. 순위·나이는 쓰지 않음. 40자 이하"},
                "reason": {"anyOf": [{"type": "string"}, {"type": "null"}],
                           "description": "마지막 소개일 이후 바뀐 점. 릴리스 노트·README 변화·CHANGELOG 변화에 근거가 없으면 null"},
                "evidenceIds": {"type": "array", "items": {"type": "string"},
                                "description": "reason의 근거 ID. release:{태그}, readme, changelog 중 입력에 허용된 값만"}
              },
              "required": ["hook", "reason", "evidenceIds"],
              "additionalProperties": false
            }
            """;

    static final String EVIDENCE_README = "readme";
    static final String EVIDENCE_CHANGELOG = "changelog";
    static final String EVIDENCE_RELEASE_PREFIX = "release:";
    static final String EVIDENCE_CHANGELOG_PREFIX = "changelog:";

    private final int maxInputChars;

    public AnalysisPrompt(int maxInputChars) {
        this.maxInputChars = maxInputChars;
    }

    public LlmRequest request(AnalysisInput input) {
        return new LlmRequest(SYSTEM_PROMPT, userPrompt(input), JSON_SCHEMA, PromptParts.MAX_TOKENS);
    }

    public static Set<String> allowedEvidenceIds(AnalysisInput input) {
        Set<String> ids = new LinkedHashSet<>();
        for (AnalysisInput.ReleaseNote r : releasesInPrompt(input)) {
            if (!tooOldForEvidence(r, input.runDate())) {
                ids.add(EVIDENCE_RELEASE_PREFIX + r.tag());
            }
        }
        for (ChangelogEntries.Entry entry : changelogInPrompt(input)) {
            ids.add(EVIDENCE_CHANGELOG_PREFIX + entry.date() + (entry.version() == null ? "" : ":" + entry.version()));
        }
        if (input.hasPreviousDetail() && notBlank(input.readmeDiff())) {
            ids.add(EVIDENCE_README);
        }
        if (input.hasPreviousDetail() && notBlank(input.changelogAdded())) {
            ids.add(EVIDENCE_CHANGELOG);
        }
        return ids;
    }

    public static boolean hasChanges(AnalysisInput input) {
        return !releasesInPrompt(input).isEmpty()
                || !changelogInPrompt(input).isEmpty()
                || (input.hasPreviousDetail() && (notBlank(input.readmeDiff()) || notBlank(input.changelogAdded())));
    }

    private static boolean tooOldForEvidence(AnalysisInput.ReleaseNote release, LocalDate runDate) {
        return daysBefore(release.publishedAt(), runDate) > EVIDENCE_MAX_AGE_DAYS;
    }

    private static long daysBefore(Instant instant, LocalDate runDate) {
        return ChronoUnit.DAYS.between(instant.atZone(CoreConfiguration.ZONE).toLocalDate(), runDate);
    }

    static List<AnalysisInput.ReleaseNote> releasesInPrompt(AnalysisInput input) {
        return releasesInPrompt(input.releases());
    }

    static List<AnalysisInput.ReleaseNote> releasesInPrompt(List<AnalysisInput.ReleaseNote> releases) {
        return releases.stream()
                .sorted(Comparator.comparing(AnalysisInput.ReleaseNote::publishedAt)
                        .reversed())
                .limit(MAX_RELEASES)
                .toList();
    }

    static List<ChangelogEntries.Entry> changelogInPrompt(AnalysisInput input) {
        return input.recentChangelog().stream()
                .sorted(Comparator.comparing(ChangelogEntries.Entry::date).reversed())
                .limit(MAX_CHANGELOG_ENTRIES)
                .toList();
    }

    String userPrompt(AnalysisInput in) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 레포 기본 정보\n");
        sb.append("- 이름: ").append(in.fullName()).append('\n');
        sb.append("- 오늘 순위: ").append(in.rank()).append("위\n");
        if (in.previousRank() == null) {
            sb.append("- 직전 순위: 없음 (순위 변화 없음)\n");
        } else {
            sb.append("- 직전 순위: ")
                    .append(in.previousRank())
                    .append("위 (순위 변화: ")
                    .append(rankChange(in.previousRank(), in.rank()))
                    .append(")\n");
        }
        sb.append("- 설명: ").append(orNone(in.description())).append('\n');
        sb.append("- 주 언어: ").append(orNone(in.language())).append('\n');
        sb.append("- 오늘 받은 스타: ").append(stars(in.todayStars())).append('\n');
        sb.append("- 총 스타: ").append(stars(in.totalStars())).append('\n');
        if (in.githubCreatedAt() == null) {
            sb.append("- GitHub 생성일: 알 수 없음\n");
        } else {
            LocalDate created =
                    in.githubCreatedAt().atZone(CoreConfiguration.ZONE).toLocalDate();
            sb.append("- GitHub 생성일: ").append(created);
            if (!created.isAfter(in.runDate())) {
                sb.append(" (오늘 기준 ")
                        .append(daysBefore(in.githubCreatedAt(), in.runDate()))
                        .append("일 전)");
            }
            sb.append('\n');
        }

        sb.append("\n## README\n");
        sb.append(nonBlank(in.readme())
                        .map(readme -> wrap(TAG_README, null, readme, maxInputChars))
                        .orElse("(README 없음)"))
                .append('\n');

        if (in.hasPreviousDetail()) {
            sb.append("\n## README 바뀐 부분 (직전 상세 수집과 비교, unified diff)\n");
            sb.append(nonBlank(in.readmeDiff())
                            .map(diff -> wrap(TAG_README_DIFF, null, diff, maxInputChars))
                            .orElse("(바뀐 부분 없음)"))
                    .append('\n');
            sb.append("\n## CHANGELOG 추가분 (직전 상세 수집 이후)\n");
            sb.append(nonBlank(in.changelogAdded())
                            .map(added -> wrap(TAG_CHANGELOG_ADDED, null, added, maxInputChars))
                            .orElse("(추가분 없음)"))
                    .append('\n');
        }

        appendChangelogEntries(sb, in);

        sb.append(
                in.hasPreviousDetail()
                        ? "\n## 릴리스 노트 (직전 상세 수집 이후 나온 새 정식 릴리스)\n"
                        : "\n## 릴리스 노트 (직전 상세 수집 기록이 없어 최근 정식 릴리스 최대 3개)\n");
        appendReleases(sb, in.releases(), in.runDate());

        appendAllowed(sb, allowedEvidenceIds(in));
        appendTooOldReleases(sb, in);

        sb.append("\n## 자세한 분석의 \"최근에 바뀐 점\"\n");
        sb.append(
                hasChanges(in)
                        ? "- 쓸 수 있음 (입력에 새 릴리스나 CHANGELOG 최근 항목, README·CHANGELOG 변화가 있음)\n"
                        : "- 쓰지 않음: 입력에 새 릴리스와 CHANGELOG 최근 항목, README·CHANGELOG 변화가 없으므로 detail.recentChanges는 null\n");
        return sb.toString();
    }

    private void appendChangelogEntries(StringBuilder sb, AnalysisInput in) {
        List<ChangelogEntries.Entry> entries = changelogInPrompt(in);
        if (entries.isEmpty()) {
            return;
        }
        sb.append("\n## CHANGELOG 최근 항목 (오늘 기준 ").append(EVIDENCE_MAX_AGE_DAYS).append("일 이내)\n");
        int total = in.recentChangelog().size();
        if (total > entries.size()) {
            sb.append("(최신 항목 ")
                    .append(entries.size())
                    .append("개만 넣었어요. 전체 ")
                    .append(total)
                    .append("개)\n");
        }
        for (ChangelogEntries.Entry entry : entries) {
            String age = "오늘 기준 " + ChronoUnit.DAYS.between(entry.date(), in.runDate()) + "일 전)\n";
            sb.append("\n### ")
                    .append(
                            entry.version() == null
                                    ? entry.date() + " ("
                                    : entry.version() + " (" + entry.date() + ", ")
                    .append(age)
                    .append(wrap(TAG_CHANGELOG_ENTRY, null, entry.body(), itemBodyMax()))
                    .append('\n');
        }
    }

    private int itemBodyMax() {
        return Math.max(1, maxInputChars / ITEM_BODY_DIVISOR);
    }

    private void appendReleases(StringBuilder sb, List<AnalysisInput.ReleaseNote> all, LocalDate runDate) {
        List<AnalysisInput.ReleaseNote> releases = releasesInPrompt(all);
        if (releases.isEmpty()) {
            sb.append("(없음)\n");
        }
        if (all.size() > releases.size()) {
            sb.append("(최신 릴리스 ")
                    .append(releases.size())
                    .append("개만 넣었어요. 전체 ")
                    .append(all.size())
                    .append("개)\n");
        }
        int releaseMax = itemBodyMax();
        for (AnalysisInput.ReleaseNote r : releases) {
            sb.append("\n### ").append(r.tag());
            if (notBlank(r.name()) && !r.name().equals(r.tag())) {
                sb.append(" — ").append(r.name());
            }
            sb.append(" (")
                    .append(r.publishedAt().atZone(CoreConfiguration.ZONE).toLocalDate())
                    .append(", 오늘 기준 ")
                    .append(daysBefore(r.publishedAt(), runDate))
                    .append("일 전)\n");
            sb.append(notBlank(r.body()) ? wrap(TAG_RELEASE_NOTE, r.tag(), r.body(), releaseMax) : "(릴리스 노트 본문 없음)")
                    .append('\n');
        }
    }

    private static void appendAllowed(StringBuilder sb, Set<String> allowed) {
        sb.append("\n## 근거 ID로 쓸 수 있는 값\n");
        if (allowed.isEmpty()) {
            sb.append("(없음 — 근거가 없으므로 reason은 null, evidenceIds는 빈 배열)\n");
        }
        for (String id : allowed) {
            sb.append("- ").append(id).append('\n');
        }
    }

    private static void appendTooOldReleases(StringBuilder sb, AnalysisInput in) {
        String tags = releasesInPrompt(in).stream()
                .filter(r -> tooOldForEvidence(r, in.runDate()))
                .map(AnalysisInput.ReleaseNote::tag)
                .collect(Collectors.joining(", "));
        if (!tags.isEmpty()) {
            sb.append("- ")
                    .append(EVIDENCE_MAX_AGE_DAYS)
                    .append("일보다 오래된 릴리스(")
                    .append(tags)
                    .append(")는 reason의 근거가 아니야. 쓰려면 detail.recentChanges에 언제 나왔는지와 함께 써.\n");
        }
    }

    public LlmRequest request(ReturnInput input) {
        return new LlmRequest(RETURN_SYSTEM_PROMPT, userPrompt(input), RETURN_JSON_SCHEMA, PromptParts.MAX_TOKENS);
    }

    public static Set<String> allowedEvidenceIds(ReturnInput input) {
        Set<String> ids = new LinkedHashSet<>();
        for (AnalysisInput.ReleaseNote r : releasesInPrompt(input.releases())) {
            ids.add(EVIDENCE_RELEASE_PREFIX + r.tag());
        }
        if (notBlank(input.readmeDiff())) {
            ids.add(EVIDENCE_README);
        }
        if (notBlank(input.changelogAdded())) {
            ids.add(EVIDENCE_CHANGELOG);
        }
        return ids;
    }

    String userPrompt(ReturnInput in) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 레포 기본 정보\n");
        sb.append("- 이름: ").append(in.fullName()).append('\n');
        sb.append("- 오늘 순위: ").append(in.rank()).append("위\n");
        sb.append("- 오늘 받은 스타: ").append(stars(in.todayStars())).append('\n');
        sb.append("- 총 스타: ").append(stars(in.totalStars())).append('\n');
        sb.append("- 마지막 소개일: ")
                .append(in.lastIntroDate())
                .append(" (오늘 기준 ")
                .append(ChronoUnit.DAYS.between(in.lastIntroDate(), in.runDate()))
                .append("일 전)\n");

        if (in.description() != null) {
            sb.append("\n## 지금 레포 설명 (JSON)\n");
            sb.append(PromptParts.descriptionJson(in.description())).append('\n');
        } else {
            sb.append("\n## 한 문장 설명\n");
            sb.append(nonBlank(in.oneLiner())
                            .map(line -> neutralize(line.replaceAll("\\s+", " ").strip()))
                            .orElse("(없음)"))
                    .append('\n');
        }

        sb.append("\n## README 바뀐 부분 (마지막 소개일의 상세 수집과 비교, unified diff)\n");
        sb.append(nonBlank(in.readmeDiff())
                        .map(diff -> wrap(TAG_README_DIFF, null, diff, maxInputChars))
                        .orElse("(바뀐 부분 없음)"))
                .append('\n');
        sb.append("\n## CHANGELOG 추가분 (마지막 소개일의 상세 수집 이후)\n");
        sb.append(nonBlank(in.changelogAdded())
                        .map(added -> wrap(TAG_CHANGELOG_ADDED, null, added, maxInputChars))
                        .orElse("(추가분 없음)"))
                .append('\n');

        sb.append("\n## 릴리스 노트 (마지막 소개일의 상세 수집 이후 나온 정식 릴리스)\n");
        appendReleases(sb, in.releases(), in.runDate());

        appendAllowed(sb, allowedEvidenceIds(in));
        return sb.toString();
    }

    static String rankChange(int previousRank, int rank) {
        int diff = previousRank - rank;
        if (diff > 0) {
            return "▲" + diff;
        }
        if (diff < 0) {
            return "▼" + -diff;
        }
        return "변화 없음";
    }

    static final int SERVER_NOTATION_FROM = 10_000;

    static String stars(@Nullable Integer n) {
        if (n == null) {
            return "알 수 없음";
        }
        String comma = NumberFormat.getIntegerInstance(Locale.US).format(n);
        return n < SERVER_NOTATION_FROM ? comma : comma + " (글에 쓸 때는 " + DisplayText.totalStars(n) + ")";
    }

    private static String orNone(@Nullable String s) {
        return nonBlank(s).orElse("(없음)");
    }

    private static boolean notBlank(@Nullable String s) {
        return s != null && !s.isBlank();
    }

    private static Optional<String> nonBlank(@Nullable String s) {
        return s == null || s.isBlank() ? Optional.empty() : Optional.of(s);
    }
}
