package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.DATE;

import com.gitjoop.core.digest.HomePreviews;
import com.gitjoop.core.digest.HomePreviews.RepoFacts;
import com.gitjoop.core.view.DigestView;
import com.gitjoop.core.view.HomePreviewView;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

public final class HomeSamples {

    public static final List<String> SCENARIOS = List.of("latest", "older", "no-sample", "none");

    private static final Map<String, RepoFacts> FACTS = Map.of(
            "acme/turbo-lint", new RepoFacts("TypeScript", 45_200, 3_412, "코드를 저장할 때마다 실수를 바로 짚어 줘요"),
            "bigcorp/fast-db", new RepoFacts("Rust", 31_800, 1_504, "데이터가 많아도 검색 결과가 바로 나와요"),
            "team/doc-gen", new RepoFacts("JavaScript", 12_400, 1_120, "코드 주석만 써 두면 문서 사이트가 생겨요"),
            "solo/tiny-ui", new RepoFacts("HTML", 8_930, 905, "버튼과 입력 칸을 바로 가져다 쓸 수 있어요"),
            "web/fast-router", new RepoFacts("Go", 20_000, 760, "웹 화면 사이를 기다리지 않고 오갈 수 있어요"),
            "classic/steady", new RepoFacts("Python", 54_100, 702, null),
            "data/csv-kit", new RepoFacts(null, 6_120, 688, "표 파일을 열지 않고도 원하는 줄만 뽑아 줘요"),
            "maker/pixel-art", new RepoFacts("Swift", 1_250, 640, null),
            "giant/framework", new RepoFacts("Elixir", 88_700, 512, "사람이 몰려도 멈추지 않는 웹 서비스를 만들어 줘요"),
            "newbie/ai-review", new RepoFacts("Shell", 5_678, 1_234, "코드 리뷰를 AI에게 맡길 수 있어요"));

    private final DigestSamples digests;

    public HomeSamples(String baseUrl) {
        this.digests = new DigestSamples(baseUrl);
    }

    public @Nullable HomePreviewView home(String scenario) {
        DigestView digest = digests.home(scenario);
        return digest == null
                ? null
                : HomePreviews.of(digest, scenario.equals("older") ? DATE.plusDays(1) : DATE, FACTS);
    }
}
