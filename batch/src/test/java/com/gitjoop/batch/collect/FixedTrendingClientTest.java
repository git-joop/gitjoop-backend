package com.gitjoop.batch.collect;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** BE-124: dev 프로필이고 값이 있을 때만 정해 둔 레포 목록을 쓰고, 값이 틀리면 이유를 말하며 뜨지 않는다. */
class FixedTrendingClientTest {

    private static final LocalDate DATE = LocalDate.parse("2026-12-25");

    /** 이름의 가나다순과 적힌 순서가 다르다. */
    private static final List<String> TEN = List.of(
            "stablyai/orca",
            "earendil-works/pi",
            "alibaba/open-code-review",
            "a/z.js",
            "b/y_x",
            "c/.github",
            "d-1/w",
            "corp_user/v",
            "0x/u",
            "Z/T");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    LocalFakeTrendingClientTest.ClockConfig.class,
                    JsoupTrendingClient.class,
                    LocalFakeTrendingClient.class,
                    FixedTrendingClient.class);

    @Test
    void dev에_값이_있으면_정해_둔_목록만_빈이고_일간_주간_모두_적힌_순서가_순위다() {
        with("dev", String.join(",", TEN)).run(context -> {
            assertThat(context).hasSingleBean(TrendingClient.class);
            TrendingClient client = context.getBean(TrendingClient.class);
            assertThat(client).isInstanceOf(FixedTrendingClient.class);
            List<TrendingItem> expected = IntStream.range(0, TEN.size())
                    .mapToObj(i -> new TrendingItem(i + 1, TEN.get(i), null, null, 1000, 100))
                    .toList();
            assertThat(client.fetchDaily()).isEqualTo(expected);
            assertThat(client.fetchDaily(DATE)).isEqualTo(expected);
            assertThat(client.fetchWeekly(DATE)).isEqualTo(expected);
            assertThat(TrendingValidator.failureReason(expected)).isEmpty();
        });
    }

    @Test
    void 쉼표_둘레의_빈칸은_무시하고_10개보다_많아도_된다() {
        List<String> eleven = new ArrayList<>(TEN);
        eleven.add("k/k");
        with("dev", " " + String.join(" , ", eleven) + " ")
                .run(context -> assertThat(context.getBean(TrendingClient.class).fetchDaily())
                        .extracting(TrendingItem::fullName)
                        .containsExactlyElementsOf(eleven));
    }

    @Test
    void dev에_값이_없으면_실제_Trending을_읽는다() {
        runner.withPropertyValues("spring.profiles.active=dev").run(context -> {
            assertThat(context).hasSingleBean(TrendingClient.class);
            assertThat(context).hasSingleBean(JsoupTrendingClient.class);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void dev에_값이_비어_있으면_실제_Trending을_읽는다(String blank) {
        with("dev", blank).run(context -> {
            assertThat(context).hasSingleBean(TrendingClient.class);
            assertThat(context).hasSingleBean(JsoupTrendingClient.class);
        });
    }

    @ParameterizedTest
    @CsvSource({
        "'', JsoupTrendingClient",
        "prod, JsoupTrendingClient",
        "local, LocalFakeTrendingClient",
        "'local,dev', LocalFakeTrendingClient"
    })
    void dev가_아니면_값이_있어도_틀려도_쓰지_않는다(String profiles, String expected) {
        for (String value : List.of(String.join(",", TEN), "https://github.com/a/b")) {
            with(profiles, value).run(context -> {
                assertThat(context).hasSingleBean(TrendingClient.class);
                assertThat(context.getBean(TrendingClient.class).getClass().getSimpleName())
                        .isEqualTo(expected);
            });
        }
    }

    @Test
    void 레포가_9개면_뜨지_않는다() {
        assertFails(String.join(",", TEN.subList(0, 9)), "레포가 10개 미만: 9개");
    }

    @ParameterizedTest
    @ValueSource(strings = {"stablyai/orca", "StablyAI/Orca"})
    void 이름이_겹치면_대소문자가_달라도_뜨지_않는다(String duplicate) {
        assertFails(String.join(",", TEN) + "," + duplicate, duplicate + "이(가) 두 번 나옴");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://github.com/stablyai/orca",
                "github.com/orca",
                "github.com/stablyai/orca",
                "orca",
                "stablyai/",
                "/orca",
                "stablyai/orca/",
                "stably ai/orca",
                "false",
                ""
            })
    void owner_name_모양이_아니면_몇_번째_값인지_말하고_뜨지_않는다(String wrong) {
        assertFails(String.join(",", TEN) + "," + wrong, "11번째 '" + wrong + "'이(가) owner/name 모양이 아님");
    }

    private ApplicationContextRunner with(String profiles, String repos) {
        return runner.withPropertyValues(
                "spring.profiles.active=" + profiles, FixedTrendingClient.REPOS_KEY + "=" + repos);
    }

    private void assertFails(String repos, String reason) {
        with("dev", repos)
                .run(context -> assertThat(context)
                        .getFailure()
                        .rootCause()
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("GITJOOP_TRENDING_FIXEDREPOS")
                        .hasMessageContaining(reason));
    }
}
