package com.gitjoop.core.sample;

import static com.gitjoop.core.sample.SampleCommon.unknown;

import com.gitjoop.core.describe.DescriptionCategory;
import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.LanguageTone;
import com.gitjoop.core.view.ChipView;
import com.gitjoop.core.view.HighlightSpan;
import com.gitjoop.core.view.HitView;
import com.gitjoop.core.view.OptionView;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import com.gitjoop.core.view.RepoArchiveView;
import com.gitjoop.core.view.RepoRowView;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class RepoArchiveSamples {

    public static final List<String> SCENARIOS =
            List.of("repos", "search", "empty-result", "empty-archive", "no-description", "categories");

    private static final String DATES_URL = "/archive/dates";

    public RepoArchiveView repoArchive(String scenario) {
        return switch (scenario) {
            case "repos" -> repos();
            case "search" -> search();
            case "empty-result" -> emptyResult();
            case "empty-archive" -> emptyArchive();
            case "no-description" -> noDescription();
            case "categories" -> categories();
            default -> throw unknown("repoArchive", scenario);
        };
    }

    public RepoArchiveView repos() {
        return new RepoArchiveView(
                "저장소 42개",
                "",
                "",
                "recent",
                "",
                chips("", ""),
                languages(""),
                sorts("recent"),
                List.of(
                        row(
                                "browser-use",
                                "browser-use",
                                "AI가 웹 브라우저를 사람처럼 조작하게 해 주는 도구예요.",
                                "Python",
                                DescriptionCategory.AI_LLM,
                                "45.2k",
                                "2026년 11월 25일",
                                null),
                        row(
                                "pdfmaker",
                                "paperkit",
                                "마크다운 문서를 깔끔한 PDF로 바꿔 줘요.",
                                "TypeScript",
                                DescriptionCategory.DOCS,
                                "5,678",
                                "2026년 11월 24일",
                                null),
                        row(
                                "photoprism",
                                "photoprism",
                                "내 서버에 두는 사진 보관함이에요.",
                                "Go",
                                DescriptionCategory.MEDIA,
                                "37.0k",
                                "2026년 11월 20일",
                                null)),
                new PagerView(
                        null,
                        "/archive?page=2",
                        List.of(
                                new PageLinkView("1", "/archive", true),
                                new PageLinkView("2", "/archive?page=2", false),
                                new PageLinkView("3", "/archive?page=3", false))),
                false,
                false,
                DATES_URL);
    }

    public RepoArchiveView search() {
        return new RepoArchiveView(
                "저장소 3개",
                "사진 백업",
                "",
                "relevance",
                "",
                chips("q=%EC%82%AC%EC%A7%84%20%EB%B0%B1%EC%97%85", ""),
                languages(""),
                searchSorts(),
                List.of(
                        new RepoRowView(
                                "/repos/immich-app/immich",
                                DisplayText.tile(DescriptionCategory.MEDIA),
                                plain("immich-app"),
                                plain("immich"),
                                List.of(
                                        new HighlightSpan("휴대폰 ", false),
                                        new HighlightSpan("사진", true),
                                        new HighlightSpan("과 동영상을 내 서버에 ", false),
                                        new HighlightSpan("백업", true),
                                        new HighlightSpan("해요.", false)),
                                "TypeScript",
                                "ts",
                                "사진·미디어",
                                "58.1k",
                                "마지막 소개 2026년 11월 18일",
                                null),
                        new RepoRowView(
                                "/repos/photoprism/photoprism",
                                DisplayText.tile(DescriptionCategory.MEDIA),
                                plain("photoprism"),
                                plain("photoprism"),
                                List.of(
                                        new HighlightSpan("내 서버에 두는 ", false),
                                        new HighlightSpan("사진", true),
                                        new HighlightSpan(" 보관함이에요.", false)),
                                "Go",
                                "go",
                                "사진·미디어",
                                "37.0k",
                                "마지막 소개 2026년 11월 20일",
                                new HitView(
                                        "저장소 설명",
                                        List.of(
                                                new HighlightSpan("휴대폰 사진 자동 ", false),
                                                new HighlightSpan("백업", true),
                                                new HighlightSpan(" · 얼굴로 사진 찾기 · 지도에서 보기", false)))),
                        new RepoRowView(
                                "/repos/shelfie/shelfie",
                                DisplayText.tile(DescriptionCategory.OTHER),
                                plain("shelfie"),
                                plain("shelfie"),
                                List.of(
                                        new HighlightSpan("책장 ", false),
                                        new HighlightSpan("사진", true),
                                        new HighlightSpan("으로 책 목록을 만들어 줘요.", false)),
                                "Python",
                                "python",
                                null,
                                "2,310",
                                "마지막 소개 2026년 11월 24일",
                                new HitView(
                                        "소개 글",
                                        List.of(
                                                new HighlightSpan("…이렇게 만든 목록은 파일로 내려받아 ", false),
                                                new HighlightSpan("백업", true),
                                                new HighlightSpan("할 수 있어요. · 책 표지를 읽는 방법", false))))),
                null,
                false,
                false,
                DATES_URL);
    }

    public RepoArchiveView emptyResult() {
        return new RepoArchiveView(
                "저장소 0개",
                "없는저장소",
                "",
                "relevance",
                "",
                chips("q=%EC%97%86%EB%8A%94%EB%A0%88%ED%8F%AC", ""),
                languages(""),
                searchSorts(),
                List.of(),
                null,
                true,
                false,
                DATES_URL);
    }

    public RepoArchiveView emptyArchive() {
        return new RepoArchiveView(
                "저장소 0개",
                "",
                "",
                "recent",
                "",
                List.of(new ChipView("전체", "0", "/archive", true)),
                List.of(new OptionView("", "모든 언어", true)),
                sorts("recent"),
                List.of(),
                null,
                true,
                true,
                DATES_URL);
    }

    public RepoArchiveView noDescription() {
        return new RepoArchiveView(
                "저장소 3개",
                "",
                "",
                "stars",
                "",
                chips("", "sort=stars"),
                languages(""),
                sorts("stars"),
                List.of(
                        row(
                                "browser-use",
                                "browser-use",
                                "AI가 웹 브라우저를 사람처럼 조작하게 해 주는 도구예요.",
                                "Python",
                                DescriptionCategory.AI_LLM,
                                "45.2k",
                                "2026년 11월 25일",
                                null),
                        row("classic", "steady", "오래 쓰인 설정 파일 도구예요.", "Rust", null, "8,812", "2026년 11월 23일", null),
                        row("newcomer", "tiny-tool", null, null, null, null, "2026년 11월 22일", null)),
                null,
                false,
                false,
                DATES_URL);
    }

    public RepoArchiveView categories() {
        List<ChipView> chips = new ArrayList<>();
        chips.add(new ChipView("전체", "9", "/archive", true));
        for (DescriptionCategory category : DescriptionCategory.values()) {
            chips.add(chip(DisplayText.categoryLabel(category), "1", DisplayText.categoryCode(category), "", ""));
        }
        return new RepoArchiveView(
                "저장소 9개",
                "",
                "",
                "recent",
                "",
                chips,
                languages(""),
                sorts("recent"),
                List.of(
                        row(
                                "browser-use",
                                "browser-use",
                                "AI가 웹 브라우저를 사람처럼 조작하게 해 주는 도구예요.",
                                "Python",
                                DescriptionCategory.AI_LLM,
                                "45.2k",
                                "2026년 11월 25일",
                                null),
                        row(
                                "pdfmaker",
                                "paperkit",
                                "마크다운 문서를 깔끔한 PDF로 바꿔 줘요.",
                                "TypeScript",
                                DescriptionCategory.DOCS,
                                "5,678",
                                "2026년 11월 24일",
                                null),
                        row(
                                "photoprism",
                                "photoprism",
                                "내 서버에 두는 사진 보관함이에요.",
                                "Go",
                                DescriptionCategory.MEDIA,
                                "37.0k",
                                "2026년 11월 23일",
                                null),
                        row(
                                "biomejs",
                                "biome",
                                "코드 모양을 맞추고 실수를 찾아 줘요.",
                                "Rust",
                                DescriptionCategory.DEV_TOOLS,
                                "21.4k",
                                "2026년 11월 22일",
                                null),
                        row(
                                "taskflow",
                                "nightly",
                                "정해 둔 시각에 할 일을 알아서 실행해요.",
                                "Go",
                                DescriptionCategory.AUTOMATION,
                                "9,310",
                                "2026년 11월 21일",
                                null),
                        row(
                                "keysafe",
                                "vaultbox",
                                "비밀번호를 암호로 잠가 보관해요.",
                                "Rust",
                                DescriptionCategory.SECURITY,
                                "14.6k",
                                "2026년 11월 20일",
                                null),
                        row(
                                "teamtalk",
                                "roundtable",
                                "팀이 함께 쓰는 대화방이에요.",
                                "TypeScript",
                                DescriptionCategory.COLLAB,
                                "7,204",
                                "2026년 11월 19일",
                                null),
                        row(
                                "skywatch",
                                "starmap",
                                "밤하늘의 별자리를 그려 줘요.",
                                "Python",
                                DescriptionCategory.OTHER,
                                "3,150",
                                "2026년 11월 18일",
                                null),
                        row("classic", "steady", "오래 쓰인 설정 파일 도구예요.", "Rust", null, "8,812", "2026년 11월 17일", null)),
                null,
                false,
                false,
                DATES_URL);
    }

    private static RepoRowView row(
            String owner,
            String name,
            @Nullable String summary,
            @Nullable String language,
            @Nullable DescriptionCategory category,
            @Nullable String starsLabel,
            String lastIntro,
            @Nullable HitView hit) {
        return new RepoRowView(
                "/repos/" + owner + "/" + name,
                DisplayText.tile(category),
                plain(owner),
                plain(name),
                summary == null ? List.of() : plain(summary),
                language,
                LanguageTone.of(language),
                category == null ? null : DisplayText.categoryLabel(category),
                starsLabel,
                "마지막 소개 " + lastIntro,
                hit);
    }

    private static List<HighlightSpan> plain(String text) {
        return List.of(new HighlightSpan(text, false));
    }

    private static List<ChipView> chips(String before, String after) {
        String all = before.isEmpty() && after.isEmpty()
                ? "/archive"
                : "/archive?" + before + (before.isEmpty() || after.isEmpty() ? "" : "&") + after;
        return List.of(
                new ChipView("전체", "42", all, true),
                chip("AI·LLM", "12", "ai-llm", before, after),
                chip("문서·글", "5", "docs", before, after),
                chip("사진·미디어", "4", "media", before, after),
                chip("개발 도구", "15", "dev-tools", before, after),
                chip("기타", "3", "other", before, after));
    }

    private static ChipView chip(String label, String count, String code, String before, String after) {
        String url = "/archive?" + (before.isEmpty() ? "" : before + "&") + "cat=" + code
                + (after.isEmpty() ? "" : "&" + after);
        return new ChipView(label, count, url, false);
    }

    private static List<OptionView> languages(String selected) {
        return List.of(
                new OptionView("", "모든 언어", selected.isEmpty()),
                new OptionView("Go", "Go", selected.equals("Go")),
                new OptionView("Python", "Python", selected.equals("Python")),
                new OptionView("Rust", "Rust", selected.equals("Rust")),
                new OptionView("TypeScript", "TypeScript", selected.equals("TypeScript")));
    }

    private static List<OptionView> sorts(String selected) {
        return List.of(
                new OptionView("", "최근 소개순", selected.equals("recent")),
                new OptionView("stars", "별 많은 순", selected.equals("stars")),
                new OptionView("name", "이름순", selected.equals("name")));
    }

    private static List<OptionView> searchSorts() {
        return List.of(
                new OptionView("", "관련도순", true),
                new OptionView("recent", "최근 소개순", false),
                new OptionView("stars", "별 많은 순", false),
                new OptionView("name", "이름순", false));
    }
}
