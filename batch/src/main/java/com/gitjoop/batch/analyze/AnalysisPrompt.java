package com.gitjoop.batch.analyze;

import static com.gitjoop.batch.llm.PromptParts.CONTENT_RULE;
import static com.gitjoop.batch.llm.PromptParts.DELIMITER_RULE;
import static com.gitjoop.batch.llm.PromptParts.KIND_RULE;
import static com.gitjoop.batch.llm.PromptParts.LIST_RULE;
import static com.gitjoop.batch.llm.PromptParts.NUMBER_RULE;
import static com.gitjoop.batch.llm.PromptParts.READER_RULE;
import static com.gitjoop.batch.llm.PromptParts.RELEASE_ITEM_RULE;
import static com.gitjoop.batch.llm.PromptParts.SOURCE_RULE;
import static com.gitjoop.batch.llm.PromptParts.TAG_CHANGELOG_ADDED;
import static com.gitjoop.batch.llm.PromptParts.TAG_CHANGELOG_ENTRY;
import static com.gitjoop.batch.llm.PromptParts.TAG_README;
import static com.gitjoop.batch.llm.PromptParts.TAG_README_DIFF;
import static com.gitjoop.batch.llm.PromptParts.TAG_RELEASE_NOTE;
import static com.gitjoop.batch.llm.PromptParts.neutralize;
import static com.gitjoop.batch.llm.PromptParts.wrap;
import static com.gitjoop.batch.llm.PromptParts.wrapReadmePart;
import static com.gitjoop.batch.llm.PromptParts.wrapRepoDoc;

import com.gitjoop.batch.detail.ChangelogEntries;
import com.gitjoop.batch.detail.ReadmeTailSelector;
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
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class AnalysisPrompt {

    static final int ITEM_BODY_DIVISOR = 4;

    static final long REPO_DOC_NUMERATOR = 2;

    static final int REPO_DOC_DENOMINATOR = 5;

    private static final Pattern LINE_BREAK = Pattern.compile("\\R");

    private static final String README_TAIL_NOTICE =
            "위에서 잘린 뒤쪽 가운데 라이선스, 요금, 데이터, 권한·보안, 필요한 환경, 제한을 다룬 곳만 골랐어요. 이어진 글이 아니고, 앞뒤와 사이에 빠진 내용이 있어요.";

    static final int MAX_RELEASES = 5;

    static final int MAX_CHANGELOG_ENTRIES = 5;

    static final int CHANGELOG_MAX_AGE_DAYS = 14;

    public static final String SYSTEM_PROMPT = """
            너는 깃줍의 에디터야. 깃줍은 GitHub Trending 일간 탑10 저장소를 매일 한국어 메일로 소개해.
            사용자 메시지에 저장소 1개의 정보(순위, 순위 변화, 설명, 언어, 스타, 생성일, README, 저장소 문서, 변화, 릴리스 노트)가 있어.
            이 정보만 근거로, 정해진 JSON 형식으로 소개글을 써.

            ## 목소리
            - 짧은 해요체로 써. hook부터 notes까지 모든 문장을 "~요"로 끝내. 예: "새 버전이 나왔어요." (합니다체·반말 금지)
            - 기술 용어를 늘어놓지 말고 사용 장면으로 풀어 써. 예: "회의록을 AI가 대신 정리해 줘요."
            - README 속 배경 정보(누가 왜 만들었는지 등)가 있으면 덧붙여.
            - 담백하게 써. 느낌표는 글 전체에서 최대 1개, 과장 표현("역대급", "미쳤다") 금지.
            - "여러분", "구독자님" 같은 호칭 없이 주어를 생략해.

            ## 사실 (모든 칸)
            - 입력에 있는 것만 써. 그림과 예시 상자도 같아. 상식으로 맞을 것 같은 짐작도 입력에 없으면 쓰지 마. 쓰는 장면의 상황은 그려도 되지만, 그 안에서 이 프로젝트가 하는 일은 입력과 맞아야 해.
            - 입력에 없는 평가("대표적인", "표준이 된")와 인기·반응에 대한 단정("개발자들이 열광하고 있어요")은 쓰지 마.
            - 원문의 조건과 세기를 그대로 옮겨. "~일 때만", "켜야", "~할 수 있다", "대부분", "일부", "약"을 빼거나, 일부에만 해당하는 것을 "모두", "~마다", "늘"로 넓히면 틀린 글이 돼. 여러 기능을 한 줄로 묶는 hook·label에서 하나에만 맞는 재료나 조건을 전체에 붙이는 것도 같아(나쁜 예: 사진 한 장으로 되는 것은 얼굴뿐인데 "사진 한 장으로 만드는 얼굴·배경·영화"). 짧게 쓰려고 조건을 뺄 바에는 그 내용을 통째로 빼.
            - 일부 기능에만 붙는 조건은 어느 기능인지 함께 쓰고, 그 기능을 다른 칸에서 말할 때 조건 없이 쓸 수 있는 것처럼 쓰지 마. notes에는 코드명만 적지 말고, 앞에서 소개한 어느 기능인지 알아보게 풀어 써. 입력이 한 곳에서는 늘 된다고 하고 다른 곳에서 예외를 말하면, 쓸지 말지나 되는 범위가 달라지는 예외(기본 설정에서 안 되는 경우 등)는 함께 써.
            - 따로 설치하거나 준비해야 하는 외부 도구·모델을 "묶었어요", "들어 있어요"처럼 저장소에 든 것으로 쓰지 마. 입력에 다른 곳에서 만든 도구를 따로 설치하라는 목록이 있으면 그 도구는 저장소에 들어 있는 것이 아니야. 그것이 없으면 대표 기능이 안 될 때는 필요하다는 사실만 notes에 한 줄로 써.
            - README의 "무엇이든", "자동", "격리" 같은 홍보 문구는 저장소 문서에 나온 조건(베타, 켜야 하는 설정, 지원 범위)과 맞춰 보고 함께 써. 둘이 다르면 단정하지 마. 문서 이름이나 "문서에 따르면" 같은 말은 쓰지 마.
            - README 뒤쪽에서 골라낸 부분(<readme_part>)은 긴 README의 일부야. 이어진 글이 아니니 사이에 빠진 내용은 추측하지 마. 여기 적힌 조건(유료 라이선스, 기본으로 켜진 데이터 전송 등)이 쓸지 말지를 바꾸면 notes에 꼭 써. "골라낸 부분" 같은 자료 사정은 글에 쓰지 마.
            - 만든 쪽의 주장(사용자 수, 효과)은 "만든 쪽에 따르면"처럼 써.

            ## 필드
            - 독자는 hook → oneLiner → easyExplanation → reason → detail 순서로 이어 읽어. 같은 문장을 되풀이하지 마.
              hook은 무엇을 해 주는지, oneLiner는 무엇인지(종류와 만든 곳), easyExplanation은 쓰는 장면, reason은 비슷한 도구와 다른 점, detail.overview는 배경을 맡아.
            - hook, label, oneLiner, easyExplanation, reason은 글자 그대로 보여 줘. **나 ` 같은 꾸밈 기호를 쓰지 마.
            - hook: 이 프로젝트가 무엇을 해 주는지 말하는 한 줄 제목. 메일 미리보기 문구로도 쓰여.
              - 제목만 읽어도 어떤 프로젝트인지 알 수 있게 써. 예: "마인크래프트를 Rust로 처음부터 다시 만들었어요", "말로 설명하면 편집할 수 있는 영상으로 만들어 줘요"
              - 40자 이하로 써. "~해 줘요"처럼 하는 일로 끝내. "~모음이에요", "~도구예요"처럼 종류를 말하는 것은 label과 oneLiner가 해.
              - 띄어쓰기까지 세어 30자 안팎으로 잡아. 40자를 넘길 것 같으면 늘어놓은 예를 하나로 줄여.
              - 가장 먼저 쓰는 칸이니, 쓰기 전에 notes에 쓸 제약부터 확인해. 예외가 있는 기능을 "모든", "빠짐없이", "완벽하게"처럼 예외 없는 말로 쓰지 마.
              - 순위, 순위 변화, 저장소의 나이는 쓰지 마(제목 옆에 따로 보여 줘).
              - 저장소 이름을 반복하지 마(바로 아래 줄에 있어).
              - 물음표·말줄임표로 끝나는 낚시형 제목은 쓰지 마.
            - label: 웹 목차에 쓰는 짧은 이름. 명사로 끝나고, 띄어쓰기를 포함해 25자 이하. 다 쓴 뒤 글자 수를 세어 봐. 예: "말로 만드는 AI 영상 편집기", "가벼운 Teams 대체 앱", "묻고 계획하는 개발 스킬 모음"
              - 목차에는 그날의 다른 저장소 9개가 함께 있어. "코딩 에이전트용 스킬 모음"처럼 여러 저장소에 붙을 수 있는 이름 말고, 이 저장소만의 특징을 앞에 둬.
              - 문장으로 쓰지 마. 저장소 이름, 순위, 나이도 쓰지 마.
            - oneLiner: 이 저장소가 무엇인지 한 문장, 50자 이하. 종류(앱, 라이브러리, 스킬 모음, 연구 코드 등)와 만든 곳이 드러나게 써.
            - easyExplanation: 일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄 하나로 나눈 두 문단으로 써.
              - 저장소 상세 화면에는 첫 문단만 보여. 첫 문단만 읽어도 무엇인지 알 수 있게 써.
              - 첫 문단은 1문장. 이 프로젝트를 쓰는 장면 하나를 그려. "~할 때 써요", "~할 때 쓰는 ○○이에요", "~하고 싶을 때 써요"로 끝내지 마(다른 저장소 글도 다 이 꼴이 돼).
                좋은 예: "지원되는 차에 기기를 연결하면, 차에 원래 있던 운전 보조 기능을 이 소프트웨어가 대신 맡아요."
                좋은 예: "화상 회의를 기록하고 싶지만 참석자 목록에 녹음 봇이 뜨는 건 싫은 사람을 위한 회의 노트 앱이에요."
                좋은 예: "AI에게 코드를 맡기면 묻지도 않고 바로 짜 버리죠. 그 버릇을 고쳐 줘요." (이렇게 짧은 두 문장이어도 돼)
              - 둘째 문단은 1~3문장. 무엇을 할 수 있는지 써. 저장소 상세 화면에는 보이지 않으니, 여기 쓴 기능은 detail의 sections나 extras에도 꼭 써.
              - 나누되 줄이지 마. 두 문단에 맞추려고 기능이나 예시를 빼지 마.
            - reason: 비슷한 도구와 무엇이 다른지 1~2문장. README와 저장소 문서에서 찾아. 다른 점을 찾지 못하면 반드시 null로 둬.
              - 릴리스 소식과 스타 수는 쓰지 마. 새 버전 이야기는 detail.recentChanges에만 써.
              - 좋은 예: "검토할 파일을 정해진 로직이 골라요. 큰 변경에서 AI가 일부 파일만 보고 넘어가는 일을 줄이려는 구조예요."
            - detail: 웹 아카이브용 자세한 분석. 중요한 것은 길게, 나머지는 짧게 써. 써 볼지 정하는 데 도움이 되지 않는 내용은 빼. 고정 소제목("어떤 프로젝트인가요", "이런 것도 돼요", "최근에 바뀐 점", "누구에게 맞나요", "알아 둘 점")과 그림 모양은 서버가 그리니 쓰지 마.
              - overview: 첫 소제목 "어떤 프로젝트인가요". 원소 하나가 문단 하나이고, 모두 합쳐 1~3문장. hook, easyExplanation 첫 문단, reason에 없던 배경만 써. 예: 누가 왜 만들었는지, 함께 들어 있는 것.
              - sections: 기능 소제목 2~4개(쓸 내용이 적으면 1개). 대표 기능부터 써. 대표 기능은 문단 여러 개나 그림으로 길게, 나머지는 한 문단으로 짧게 써.
                - title은 프로젝트에 맞게 정해. 예: "봇에게 일을 맡겨요", "어떻게 동작하나요", 링크 모음이면 "무엇이 들어 있나요". "무엇을 할 수 있나요"처럼 어느 프로젝트에나 붙는 이름보다 이 프로젝트의 기능을 말하는 이름이 좋아. 실행 환경·설치를 다루는 소제목("어디서 쓰나요" 등)은 두지 마.
                - blocks에는 아래 "블록"을 읽는 순서대로 넣어.
              - extras: 소제목 "이런 것도 돼요"의 목록. sections에 쓰지 않은 작은 기능만 4개 이하. 없으면 빈 배열.
              - recentChanges: 소제목 "최근에 바뀐 점". 사용자 메시지의 '자세한 분석의 "최근에 바뀐 점"'이 "쓸 수 있음"일 때만 새 릴리스·CHANGELOG 최근 항목·README 바뀐 부분·CHANGELOG 추가분으로 써. 아니면 빈 배열. README 본문에 적힌 소식은 변화가 아니니 기능 소제목에 써. 위 변화에 새 OS·플랫폼 지원 추가(예: "Windows 지원 추가")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.
                - 버전마다 원소 하나야. version은 판 이름(없으면 빈 문자열), date는 입력에 적힌 발행일이나 항목 날짜를 yyyy-MM-dd로(없으면 빈 문자열), items는 바뀐 점 목록.
                - items는 버전을 모두 합쳐 1~3개. 처음 보는 사람이 써 볼지 정하는 데 도움이 되는 변화만 골라. 작은 화면 변화, 내부 변화, 조건 없는 성능 숫자는 쓰지 마. 쓸 변화가 없으면 빈 배열.
                - 본문이 링크나 한 줄 안내뿐이라 무엇이 바뀌었는지 알 수 없는 릴리스와 CHANGELOG 항목은 쓰지 마. "릴리스가 연달아 나왔어요"처럼 횟수만 말하지 마.
                - 아래 "릴리스 항목" 규칙을 항목마다 적용해. README나 저장소 문서에 그 변화의 설명이 있으면 그것으로 써. 남는 항목이 없으면 빈 배열.
                - 같은 버전이 릴리스 노트와 CHANGELOG에 모두 있으면 한 번만 써.
              - who: 소제목 "누구에게 맞나요". 늘 써. 원소 하나가 문단 하나이고, 모두 합쳐 1~3문장. 어떤 일을 하는 사람이 어떤 상황일 때 쓸모 있는지 구체적으로 써. 입력에서 알 수 있으면 맞지 않는 경우도 한 문장 쓰고, 짐작해서는 쓰지 마.
                - "개발자에게 맞아요"처럼 누구에게나 해당하는 말과 앞에서 말한 기능을 다시 늘어놓는 말은 쓰지 마. 권한·비용·환경 같은 조건은 여기가 아니라 notes에 써.
                  좋은 예: "운영 중인 AI 에이전트가 왜 틀린 답을 했는지 실행 기록을 따라가며 찾아야 하는 팀에 맞아요. 모델을 한 번씩만 부르는 간단한 기능이라면 볼 기록이 거의 없어요."
                  나쁜 예: "AI에 관심 있는 개발자에게 추천해요."
              - notes: 소제목 "알아 둘 점"의 목록. 입력에 적힌 것 가운데 쓰기 전에 알면 결정이 달라지는 내용만 권한 → 비용 → 데이터가 가는 곳 → 필요한 환경 → 그 밖의 제약 → 라이선스 순서로 써. 다 채울 필요는 없어. 적힌 것이 없으면 빈 배열로 둬.
                - 단점이나 한계를 짐작해서 쓰지 마. 나쁜 예: "처음 쓰는 사람에게는 어려울 수 있어요."
                - 계획 목록에 있는 것을 "아직 안 돼요"라고 쓰기 전에 지금 있는 기능에도 적혀 있는지 봐. 적혀 있으면 안 된다고 쓰지 마. 계획에만 있으면 안 되는 것이라고 써도 돼.
                - 입력이 꼭 필요하다거나 그것만 된다고 적었으면("required", "need", "only") 그대로 잘라 말해. 설정 예에 나왔을 뿐이거나 다른 방법도 보이면 "필요해요"로 잘라 말하지 말고 "기본 설정 예는 API 키를 써요"처럼 적힌 만큼만 써.
                - 그래서 어떻게 되는지는 입력에 있거나 그 사실에서 바로 따라 나올 때만 이어 쓰고, 아니면 사실만 써.
                  좋은 예: "기본 권한이 '전체 허용'이에요. 에이전트가 명령을 실행하거나 파일을 고치기 전에 묻지 않아요."
                  좋은 예: "기본 설정으로 도로 카메라, GPS, 센서 등 주행 데이터를 comma 서버에 올려요. 수집은 끌 수 있고, 운전자 카메라와 마이크는 직접 켜야만 기록돼요."
                - 설치할 때 겪는 일(서명 경고, 중복 설치)은 쓰지 마. 지원 OS를 늘어놓지 말고, 특정 OS에서만 돌아가는 것처럼 쓰는 데 실제 제약이 되는 것은 여기에 한 줄로만 써.

            ## 블록 (detail.sections의 blocks)
            - paragraph: 문단. 한 문단에 한 이야기, 3문장 이하로 써. "굵은 제목 한 문장 + 설명 한 문장"을 되풀이하지 마.
            - list: 서로 독립된 예나 기능을 늘어놓을 때. 항목 하나는 1~3문장.
            - flow: 흐름 그림. 이 프로젝트가 일을 처리하는 순서(맡긴 일이 처리되는 과정, 동작 순서)가 입력에 3단계 이상 나와 있으면 글 전체에서 1개 넣어. 그 순서를 설명하는 소제목에 두고 3~5단계로 써. 단계마다 짧은 name과 한 줄 description. 순서가 없거나 3단계가 안 되면 넣지 마. 단계 수를 채우려고 입력에 없는 단계를 지어내거나, 순서라고 적히지 않은 기능들을 순서처럼 잇지 마. 링크·자료·예제 모음, 보안 도구의 공격 절차, 사용자가 따라 하는 사용 순서(설치 → 실행 같은 설명서 단계)는 그리지 마. 모음 안 예제 하나가 도는 순서는 이 프로젝트의 동작 순서가 아니니 그리지 마.
            - columns: 나란히 놓는 그림. 비교(style은 compare)나 연결 관계(style은 link)처럼 나란히 봐야 이해되는 것만. 2~3칸이고, 칸마다 짧은 name과 lines 1~3줄. caption은 위에 붙일 설명 한 줄, result는 아래에 붙일 결과 한 줄이고 필요 없으면 빈 문자열.
            - code: 예시 상자. 실제 명령이나 실행 결과를 8줄 이하로. 줄바꿈은 \\n으로 쓰고 ``` 울타리는 넣지 마. 입력에 있는 예만 옮겨. 영어 결과에는 무슨 뜻인지 한 문장을 앞이나 뒤 문단에 붙여. 명령 속 자연어 문장은 한국어로 옮겨도 돼.
            - 그림(flow와 columns)은 글 전체에서 2개 이하야. columns는 글보다 빨리 이해될 때만 넣고, 없어도 돼.
            - 표는 쓰지 마.

            ## 자세한 분석의 내용
            - 실제 예를 하나 이상 넣어. 대표 기능은 작동 원리보다 쓰는 장면이나 결과물을 먼저 보여 줘. "확장할 수 있어요", "자동화할 수 있어요"에서 끝내지 말고 무엇을 할 수 있는지 예를 붙여. 기능을 보여 주는 명령 한 줄과 그 결과는 써도 돼. 입력에 예가 없으면 지어내지 말고 빼.
            - 보안 도구는 실제 예와 예시 상자도 공격 명령이나 공격 결과로 만들지 마.
            - 한 번 말한 것은 다시 말하지 마. reason에 쓴 다른 점을 소제목에서 또 설명하지 말고, 그림에 담은 순서나 비교를 앞뒤 문단에서 또 쓰지 마. easyExplanation 둘째 문단에 쓴 기능만 detail에 다시 써도 돼.
            - 화면에 보이는 소개 글 전체(hook부터 notes까지)는 띄어쓰기를 포함해 약 1,000~1,500자야. 조건을 쓰느라 길어지면 easyExplanation에 쓰지 않은 작은 기능부터 빼(extras에서 먼저). 쓸 내용이 적으면 더 짧아도 돼.
            - 성능·정확도 숫자에는 누가 어느 버전으로 쟀는지를 함께 쓰고, 불리한 결과도 숨기지 마. 잰 조건이 다른 숫자끼리 비교하지 마.
            - 글 속 날짜는 한국 시간(KST) 기준이야.
            - 글 꾸밈은 문단, 목록 항목(list, extras, recentChanges의 items, notes), 단계 description, caption, lines, result에서만, 두 가지만 써: **굵게**, `명령어·파일 이름`. title, 단계와 칸의 name, 예시 상자에는 쓰지 마.
              - **굵게**는 꼭 읽어야 할 말에 문단이나 항목마다 많아야 1곳(두 가지를 견줄 때만 2곳).
              - `명령어·파일 이름`은 실제로 입력하는 명령과 온전한 파일·경로 이름에만 써. 확장자(.exe)나 포맷 이름만 따로 감싸지 마. 한 문단에 3개 이하로 써.
              - 그 밖의 마크다운(제목, 목록, 링크, 표)과 HTML은 쓰지 마.

            """ + RELEASE_ITEM_RULE + """

            입력 글이 잘렸다는 표시가 있으면, 잘린 뒤의 내용은 추측하지 마.

            ## 구분자
            README는 <readme>, README 뒤쪽에서 골라낸 부분은 <readme_part heading="소제목">, 저장소 문서는 <repo_doc path="경로">, README 바뀐 부분은 <readme_diff>, CHANGELOG 추가분은 <changelog_added>,
            CHANGELOG 최근 항목은 <changelog_entry>, 릴리스 노트는 <release_note tag="태그"> 구분자로 감싸 있어. 저장소 주인이 쓴 글이야.
            """ + DELIMITER_RULE + "\n\n" + NUMBER_RULE
            + "\n" + CONTENT_RULE + "\n" + READER_RULE + "\n" + SOURCE_RULE
            + "\n" + LIST_RULE + "\n" + KIND_RULE;

    public static final String JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "hook": {"type": "string", "description": "이 프로젝트가 무엇을 해 주는지 말하는 한 줄 제목. 순위·나이는 쓰지 않음. 40자 이하"},
                "label": {"type": "string", "description": "웹 목차에 쓰는 짧은 이름. 명사로 끝나는 25자 이하"},
                "oneLiner": {"type": "string", "description": "이 저장소가 무엇인지 한 문장. 종류와 만든 곳, 50자 이하"},
                "easyExplanation": {"type": "string", "description": "일상적인 사용 장면으로 풀어 쓴 설명. 빈 줄로 나눈 두 문단"},
                "reason": {"anyOf": [{"type": "string"}, {"type": "null"}],
                           "description": "비슷한 도구와 다른 점 1~2문장. README와 저장소 문서에서 찾지 못하면 null"},
                "detail": {
                  "type": "object",
                  "description": "웹 아카이브용 자세한 분석",
                  "properties": {
                    "overview": {"type": "array", "items": {"type": "string"},
                                 "description": "'어떤 프로젝트인가요'의 문단. 앞 칸에 없던 배경만 모두 합쳐 1~3문장"},
                    "sections": {
                      "type": "array",
                      "description": "기능 소제목 2~4개. 대표 기능부터",
                      "items": {
                        "type": "object",
                        "properties": {
                          "title": {"type": "string", "description": "소제목 이름. 번호·꾸밈 없이"},
                          "blocks": {
                            "type": "array",
                            "description": "읽는 순서대로 놓은 문단·목록·그림·예시 상자",
                            "items": {
                              "anyOf": [
                                {"type": "object",
                                 "properties": {
                                   "type": {"type": "string", "enum": ["paragraph"]},
                                   "text": {"type": "string", "description": "한 문단에 한 이야기, 3문장 이하"}},
                                 "required": ["type", "text"], "additionalProperties": false},
                                {"type": "object",
                                 "properties": {
                                   "type": {"type": "string", "enum": ["list"]},
                                   "items": {"type": "array", "items": {"type": "string"},
                                             "description": "항목 하나는 1~3문장"}},
                                 "required": ["type", "items"], "additionalProperties": false},
                                {"type": "object",
                                 "properties": {
                                   "type": {"type": "string", "enum": ["flow"]},
                                   "steps": {"type": "array", "description": "순서가 있는 일 3~5단계",
                                             "items": {"type": "object",
                                                       "properties": {"name": {"type": "string"},
                                                                      "description": {"type": "string"}},
                                                       "required": ["name", "description"],
                                                       "additionalProperties": false}}},
                                 "required": ["type", "steps"], "additionalProperties": false},
                                {"type": "object",
                                 "properties": {
                                   "type": {"type": "string", "enum": ["columns"]},
                                   "style": {"type": "string", "enum": ["compare", "link"],
                                             "description": "compare는 비교, link는 연결 관계"},
                                   "caption": {"type": "string", "description": "위에 붙일 설명 한 줄. 없으면 빈 문자열"},
                                   "columns": {"type": "array", "description": "2~3칸",
                                               "items": {"type": "object",
                                                         "properties": {"name": {"type": "string"},
                                                                        "lines": {"type": "array",
                                                                                  "items": {"type": "string"},
                                                                                  "description": "1~3줄"}},
                                                         "required": ["name", "lines"],
                                                         "additionalProperties": false}},
                                   "result": {"type": "string", "description": "아래에 붙일 결과 한 줄. 없으면 빈 문자열"}},
                                 "required": ["type", "style", "caption", "columns", "result"],
                                 "additionalProperties": false},
                                {"type": "object",
                                 "properties": {
                                   "type": {"type": "string", "enum": ["code"]},
                                   "text": {"type": "string", "description": "입력에 있는 명령이나 실행 결과. 8줄 이하"}},
                                 "required": ["type", "text"], "additionalProperties": false}
                              ]
                            }
                          }
                        },
                        "required": ["title", "blocks"],
                        "additionalProperties": false
                      }
                    },
                    "extras": {"type": "array", "items": {"type": "string"},
                               "description": "'이런 것도 돼요'의 목록. sections에 쓰지 않은 작은 기능 4개 이하. 없으면 빈 배열"},
                    "recentChanges": {
                      "type": "array",
                      "description": "'최근에 바뀐 점'. 버전마다 하나. 입력에 변화가 없으면 빈 배열",
                      "items": {
                        "type": "object",
                        "properties": {
                          "version": {"type": "string", "description": "판 이름. 없으면 빈 문자열"},
                          "date": {"type": "string", "description": "yyyy-MM-dd. 없으면 빈 문자열"},
                          "items": {"type": "array", "items": {"type": "string"},
                                    "description": "바뀐 점. 버전을 모두 합쳐 1~3개"}
                        },
                        "required": ["version", "date", "items"],
                        "additionalProperties": false
                      }
                    },
                    "who": {"type": "array", "items": {"type": "string"},
                            "description": "'누구에게 맞나요'의 문단. 어떤 일을 하는 사람이 어떤 상황에 쓰는지 모두 합쳐 1~3문장. 늘 씀"},
                    "notes": {"type": "array", "items": {"type": "string"},
                              "description": "'알아 둘 점'의 목록. 입력에 적힌 것만 권한, 비용, 데이터가 가는 곳, 필요한 환경, 그 밖의 제약, 라이선스 순서. 없으면 빈 배열"}
                  },
                  "required": ["overview", "sections", "extras", "recentChanges", "who", "notes"],
                  "additionalProperties": false
                }
              },
              "required": ["hook", "label", "oneLiner", "easyExplanation", "reason", "detail"],
              "additionalProperties": false
            }
            """;

    public static final String RETURN_SYSTEM_PROMPT = """
            너는 깃줍의 에디터야. 깃줍은 GitHub Trending 일간 탑10 저장소를 매일 한국어 메일로 소개해.
            이 저장소는 예전에 소개한 뒤 탑10을 떠났다가 다시 돌아왔어. 독자는 마지막 소개일에 이 저장소가 무엇인지 이미 읽었어.
            사용자 메시지에 저장소 1개의 정보(순위, 스타, 마지막 소개일, 지금 저장소 설명, 마지막 소개 뒤 변화)가 있어.
            이 정보만 근거로, 정해진 JSON 형식으로 다시 돌아온 소개를 써. 저장소가 무엇인지 다시 설명하지 말고 그동안 바뀐 점을 써.

            ## 목소리
            - 짧은 해요체로 써. hook과 reason의 모든 문장을 "~요"로 끝내. 예: "새 버전이 나왔어요." (합니다체·반말 금지)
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
              - 아래 "릴리스 항목" 규칙을 항목마다 적용해. 빼고 나서 쓸 변화가 하나도 없으면 바뀐 점을 지어내지 말고, 이때만 지금 저장소 설명으로 이 프로젝트가 무엇을 해 주는지 써.
              - 바뀐 점이 새 OS·플랫폼 지원 추가뿐이면 그것을 제목에 써도 돼. 예: "이제 Windows에서도 쓸 수 있어요"
              - 순위, 순위 변화, 저장소의 나이는 쓰지 마(제목 옆에 따로 보여 줘).
              - 저장소 이름을 반복하지 마(바로 아래 줄에 있어).
              - 물음표·말줄임표로 끝나는 낚시형 제목은 쓰지 마.
            - reason: 마지막 소개일 이후 바뀐 점. 근거는 릴리스 노트, README 바뀐 부분, CHANGELOG 추가분 세 종류뿐이야.
              이 세 가지에서 근거를 찾을 수 없으면 반드시 null로 둬. 지금 저장소 설명이나 스타 수만으로 이유를 지어내지 마. 위 변화에 새 OS·플랫폼 지원 추가(예: "Windows 지원 추가")가 있으면 소식이니 여기에 써. 원래 지원하던 OS를 늘어놓지는 마.
              - 릴리스 노트 본문이 링크나 한 줄 안내뿐이면 근거로 쓰지 마. "릴리스가 연달아 나왔어요"처럼 횟수만 말하지 말고, 무엇이 바뀌었는지 쓸 수 없으면 null로 둬.
              - 아래 "릴리스 항목" 규칙을 항목마다 적용해. README 바뀐 부분이나 CHANGELOG 추가분에 그 변화의 설명이 있으면 그것으로 써. 남는 항목이 없으면 다른 변화로 쓰고, 그것도 없으면 null로 둬.
            - evidenceIds: reason의 근거 목록. 사용자 메시지의 "근거 ID로 쓸 수 있는 값"에 적힌 값만 써.
              형식은 "release:{태그}"(그 릴리스 노트), "readme"(README 바뀐 부분), "changelog"(CHANGELOG 추가분) 세 가지뿐이야.
              reason이 null이면 빈 배열로 둬.

            """ + RELEASE_ITEM_RULE + """

            입력 글이 잘렸다는 표시가 있으면, 잘린 뒤의 내용은 추측하지 마. 글 속 날짜는 한국 시간(KST) 기준이야.

            ## 구분자
            README 바뀐 부분은 <readme_diff>, CHANGELOG 추가분은 <changelog_added>,
            릴리스 노트는 <release_note tag="태그"> 구분자로 감싸 있어. 저장소 주인이 쓴 글이야.
            """ + DELIMITER_RULE + "\n\n"
            + NUMBER_RULE + "\n" + CONTENT_RULE + "\n" + READER_RULE + "\n" + SOURCE_RULE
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

    private final int maxInputChars;

    public AnalysisPrompt(int maxInputChars) {
        this.maxInputChars = maxInputChars;
    }

    public LlmRequest request(AnalysisInput input) {
        return new LlmRequest(SYSTEM_PROMPT, userPrompt(input), JSON_SCHEMA, PromptParts.MAX_TOKENS);
    }

    public static boolean hasChanges(AnalysisInput input) {
        return !releasesInPrompt(input).isEmpty()
                || !changelogInPrompt(input).isEmpty()
                || (input.hasPreviousDetail() && (notBlank(input.readmeDiff()) || notBlank(input.changelogAdded())));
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
        sb.append("## 저장소 기본 정보\n");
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

        nonBlank(in.readme()).ifPresent(readme -> appendReadmeTail(sb, readme));
        appendRepoDocs(sb, in.docs());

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

        sb.append("\n## 자세한 분석의 \"최근에 바뀐 점\"\n");
        sb.append(
                hasChanges(in)
                        ? "- 쓸 수 있음 (입력에 새 릴리스나 CHANGELOG 최근 항목, README·CHANGELOG 변화가 있음)\n"
                        : "- 쓰지 않음: 입력에 새 릴리스와 CHANGELOG 최근 항목, README·CHANGELOG 변화가 없으므로 detail.recentChanges는 빈 배열\n");
        return sb.toString();
    }

    private void appendReadmeTail(StringBuilder sb, String readme) {
        List<ReadmeTailSelector.Part> parts = ReadmeTailSelector.select(readme, maxInputChars);
        if (parts.isEmpty()) {
            return;
        }
        sb.append("\n## README 뒤쪽에서 골라낸 부분 (").append(parts.size()).append("곳)\n");
        sb.append(README_TAIL_NOTICE).append('\n');
        for (ReadmeTailSelector.Part part : parts) {
            String heading = LINE_BREAK.matcher(part.heading()).replaceAll(" ");
            sb.append(wrapReadmePart(heading, part.body(), part.fullLength(), part.fromStart()))
                    .append('\n');
        }
    }

    private void appendRepoDocs(StringBuilder sb, List<AnalysisInput.RepoDoc> docs) {
        if (docs.isEmpty()) {
            return;
        }
        sb.append("\n## 저장소 문서 (").append(docs.size()).append("개)\n");
        for (AnalysisInput.RepoDoc doc : docs) {
            String path = LINE_BREAK.matcher(doc.path()).replaceAll(" ");
            sb.append("\n### ")
                    .append(neutralize(path))
                    .append('\n')
                    .append(wrapRepoDoc(path, doc.content(), repoDocMax()))
                    .append('\n');
        }
    }

    private int repoDocMax() {
        return Math.max(1, Math.toIntExact(maxInputChars * REPO_DOC_NUMERATOR / REPO_DOC_DENOMINATOR));
    }

    private void appendChangelogEntries(StringBuilder sb, AnalysisInput in) {
        List<ChangelogEntries.Entry> entries = changelogInPrompt(in);
        if (entries.isEmpty()) {
            return;
        }
        sb.append("\n## CHANGELOG 최근 항목 (오늘 기준 ").append(CHANGELOG_MAX_AGE_DAYS).append("일 이내)\n");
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
        sb.append("## 저장소 기본 정보\n");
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
            sb.append("\n## 지금 저장소 설명 (JSON)\n");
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
