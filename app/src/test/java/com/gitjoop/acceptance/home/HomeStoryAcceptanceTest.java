package com.gitjoop.acceptance.home;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static com.gitjoop.acceptance.support.MultiDayRunner.promptKey;
import static com.gitjoop.acceptance.support.MultiDayRunner.returnAnalysis;
import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.design.DesignAcceptanceSupport;
import com.gitjoop.acceptance.support.FakeGitHubClient.RepoResponse;
import com.gitjoop.acceptance.support.FakeLlmClient.Behavior;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-040 (F-029, DEC-57): 첫 화면 "메일에서는 이렇게 전달해요"는 그날 실제로 보낸 메일 카드와 같은 글이다.
 *
 * <p>어느 레포를 고르는지와 새 레포가 모두 짧은 소개인 날은 {@link BurrowHomeAcceptanceTest}가 본다.
 */
@DisplayName("F-029 첫 화면의 소개 글과 메일 카드")
class HomeStoryAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_12 = LocalDate.of(2026, 12, 12);
    private static final LocalDate DEC_13 = LocalDate.of(2026, 12, 13);

    private static final String PICK = "fresh/pick";
    private static final String LATER = "fresh/later";
    private static final String BACK = "back/again";

    private static final String HOOK = "회의가 끝나면 할 일이 정리돼 있어요";
    private static final String ONE_LINER = "회의 녹음에서 할 일을 찾아 줘요.";
    private static final String REASON = "다른 도구와 달리 한국어 문서도 그대로 읽어요.";
    private static final String EASY = "비유하면 회의마다 따라오는 서기와 같아요.";

    @Test
    @DisplayName("TE-040: 소개 글 구역의 제목·한 줄 소개·이유가 그날 메일 카드의 글과 같고, 메일에 없는 쉬운 설명은 없다")
    void storyEqualsThatDaysMailCard() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        List<String> top = names("base", "k", 10);
        runDay(DEC_12, list(top));
        List<String> today = new ArrayList<>(top);
        today.set(2, PICK);
        today.set(5, LATER);
        runDay(
                DEC_13,
                list(today),
                () -> llm.forPrompt(promptKey(PICK), Behavior.success("""
                {"hook":"%s","oneLiner":"%s","easyExplanation":"%s","reason":"%s",\
                "detail":{"overview":["자세한 설명"],"sections":[{"title":"이렇게 써요",\
                "blocks":[{"type":"paragraph","text":"명령 하나로 시작해요"}]}],\
                "extras":[],"recentChanges":[],"who":[],"notes":[]}}""".formatted(HOOK, ONE_LINER, EASY, REASON))));

        Element card = Jsoup.parse(dailyMailOn(DEC_13).html())
                .select("a[href=https://github.com/" + PICK + "]")
                .getFirst()
                .closest("td");
        assertThat(card).as("메일 카드").isNotNull();
        String mailHook = card.select("p").getFirst().text();
        String mailReason = card.select("strong:containsOwn(왜 주목받나요?) + span").text();
        assertThat(card.select("p").eachText()).as("메일 카드의 글").startsWith(HOOK).contains(ONE_LINER);
        assertThat(mailReason).as("메일 카드의 이유").isEqualTo(REASON);

        Document home = open("/").doc();

        assertThat(home.select("main h2").eachText()).as("구역 제목").contains("메일에서는 이렇게 전달해요");
        Element story = home.select(".home-story").getFirst();
        assertThat(story.select("h3").eachText()).as("제목").containsExactly(mailHook);
        assertThat(card.select("p").eachText())
                .as("한 줄 소개는 메일 카드의 문단이다")
                .contains(story.select(".home-story__line").text());
        assertThat(story.select(".home-story__line").eachText()).as("한 줄 소개").containsExactly(ONE_LINER);
        assertThat(story.select(".home-story__why p").eachText()).as("이유").containsExactly(mailReason);
        assertThat(story.text()).as("쉬운 설명").doesNotContain(EASY, "쉽게 설명하면");
        assertThat(open("/archive/" + DEC_13)
                        .doc()
                        .getElementById("fresh--pick")
                        .text())
                .as("대조군: 그날 W9에는 쉬운 설명이 있다")
                .contains(EASY);
    }

    @Test
    @DisplayName("TE-040: 새로 들어온 것이 다시 돌아온 소개뿐이면 전체 소개가 없으므로 판과 4~10위는 있고 소개 글 구역은 없다")
    void returnedOnlyDayHasNoStory() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        List<String> first = new ArrayList<>(names("old", "a", 9));
        first.add(BACK);
        runDay(DEC_1, list(first));
        List<String> top = names("base", "k", 10);
        runDay(DEC_12, list(top));
        List<String> today = new ArrayList<>(top);
        today.set(0, BACK);
        runDay(DEC_13, list(today), () -> {
            github.givenRepo(BACK, RepoResponse.of(BACK).withReadme("# 다시\n\n한국어 지원\n"));
            llm.forPrompt(promptKey(BACK), Behavior.success(returnAnalysis("한국어를 들고 왔어요", "한국어를 지원해요.", "readme")));
        });
        assertThat(introductionOn(DEC_13, BACK)).as("12/13 준비").containsEntry("volume", "RETURN");

        Document home = open("/").doc();

        assertThat(home.select(".home-board__date").text()).as("기준 날짜").isEqualTo("12월 13일 (일)");
        assertThat(home.select("main h2").eachText())
                .as("구역 제목")
                .containsExactly("오늘 주운 저장소", "이런 저장소도 주웠어요", "자주 묻는 질문", "내일 아침 8시에 만나요");
        assertThat(home.select(".home-story")).as("소개 글 구역").isEmpty();
    }
}
