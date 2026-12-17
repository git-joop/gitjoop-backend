package com.gitjoop.acceptance.design;

import static com.gitjoop.acceptance.support.MultiDayRunner.list;
import static com.gitjoop.acceptance.support.MultiDayRunner.names;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.core.run.DailyRunStatus;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.imageio.ImageIO;
import org.assertj.core.api.SoftAssertions;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * TE-024 시나리오 1~3: 1위 순위 옆 응원 표정, W10 소개 기록의 표정과 {@code 다시 왔어요} 태그, 0개인 날의 빈손 (F-043, F-012, F-013, F-029, F-042, DEC-33,
 * DESIGN.md §5.2·§8.1, 04-ui-design.md §4.1·§4.3·§4.5·§7.2, 02-architecture.md §6.3 {@code face}·{@code entryTag}·{@code emptyHandedFace}).
 *
 * <p>그날은 실제 하루 배치로 만든다(가짜 Trending·GitHub·AI). 처음 들어온·다시 돌아온·계속 있는 구분은 선별 단계가 탑10 이력으로 정하고, 짧은 소개는
 * 그날 상세 수집 실패(가짜 GitHub)로 만든다. 마지막 소개일이 없는 다시 돌아온 레포는 공개되지 않은 날(발송을 놓친 날)의 수집 이력으로 만든다.
 *
 * <p>표정은 그림 파일(자리)과 대체 글 둘 다로 본다. W1의 줍더지는 새로 들어왔는지와 상관없이 순위로만 정하고 태그가 없다
 * (DESIGN.md §11.4, 04-ui-design.md §7.2).
 */
class EntryFaceAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate MISSED_DAY = LocalDate.of(2026, 11, 30);
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_2 = LocalDate.of(2026, 12, 2);
    private static final LocalDate DEC_8 = LocalDate.of(2026, 12, 8);
    private static final LocalDate DEC_9 = LocalDate.of(2026, 12, 9);

    private static final String RETURN_TAG = "다시 왔어요";
    private static final String WELCOME_READER = "face-welcome@example.com";

    private static final Face CHEERING = new Face("mole-09-cheering", "오늘의 1위");
    private static final Face SURPRISED = new Face("mole-03-surprised", "처음 들어온 레포");
    private static final Face RELIEVED = new Face("mole-08-relieved", "다시 돌아온 레포");

    /** W1의 1~10위 줍더지 (DESIGN.md §11.4 "순위별 줍더지"). */
    private static final List<Face> HOME_MOLES = List.of(
            CHEERING,
            new Face("mole-02-excited", ""),
            new Face("mole-03-surprised", ""),
            new Face("mole-01-basic", ""),
            new Face("mole-08-relieved", ""),
            new Face("mole-04-sleepy", ""),
            new Face("mole-03-surprised", ""),
            new Face("mole-02-excited", ""),
            new Face("mole-01-basic", ""),
            new Face("mole-08-relieved", ""));

    private static final String MAIL_FACE_PREFIX = MailLinks.BASE_URL + "/brand/png/mole-";
    private static final String WEB_FACE_PREFIX = "/brand/svg/mole-";

    /** 표정 하나: 그림 파일 자리(예: {@code mole-09-cheering})와 대체 글. */
    record Face(String file, String alt) {}

    /** 한 줄에서 본 것: 표정(없으면 null)과 {@code 다시 왔어요} 태그 수. */
    record Seen(@Nullable Face face, int tags) {}

    /** 기대하는 줄: 순서(1부터), 레포, 카드 표정(1위만, 없으면 null), W10 소개 기록 표정, 태그 여부. */
    record Expected(int order, String repo, @Nullable Face cardFace, Face logFace, boolean tag, String what) {}

    // ── 시나리오 1 ─────────────────────────────────────────────

    private static final String FIRST_TOP = "first/top";
    private static final String FIRST_SHORT = "first/short";
    private static final String FIRST_PLAIN = "first/plain";
    private static final String BACK_TOLD = "back/told";
    private static final String BACK_NEVER = "back/never";
    private static final String BACK_SHORT = "back/short";
    private static final List<String> STAYS = names("stay", "s", 10);

    private static final List<Expected> SCENARIO1 = List.of(
            new Expected(1, FIRST_TOP, CHEERING, CHEERING, false, "1위 처음 들어온 레포"),
            new Expected(2, FIRST_SHORT, null, SURPRISED, false, "짧은 소개로 바뀐 처음 들어온 레포"),
            new Expected(3, FIRST_PLAIN, null, SURPRISED, false, "처음 들어온 레포"),
            new Expected(4, BACK_TOLD, null, RELIEVED, true, "다시 돌아온 소개 레포"),
            new Expected(5, BACK_NEVER, null, RELIEVED, true, "마지막 소개일이 없는 다시 돌아온 레포(전체 소개)"),
            new Expected(6, BACK_SHORT, null, RELIEVED, true, "짧은 소개로 바뀐 다시 돌아온 레포"));

    /**
     * 11/30 발송을 놓친 날(공개 안 됨)에 back/never가 탑10, 12/1 back/told·back/short가 탑10(공개), 12/8 stay 10개가 탑10, 12/9 시나리오 1의
     * 날. 12/9에 first/short·back/short는 상세 수집 실패로 짧은 소개가 된다.
     */
    private List<String> scenario1Day() {
        data.activeSubscriber(SUBSCRIBER);
        data.successfulSnapshot(
                MISSED_DAY, DailyRunStatus.SEND_MISSED, list(concat(List.of(BACK_NEVER), names("missed", "m", 9))));
        runDay(DEC_1, list(concat(List.of(BACK_TOLD, BACK_SHORT), names("old", "a", 8))));
        runDay(DEC_8, list(STAYS));
        List<String> top = concat(
                List.of(FIRST_TOP, FIRST_SHORT, FIRST_PLAIN, BACK_TOLD, BACK_NEVER, BACK_SHORT), STAYS.subList(0, 4));
        runDay(DEC_9, list(top), () -> {
            github.givenFailure(FIRST_SHORT);
            github.givenFailure(BACK_SHORT);
        });

        Map<String, String[]> kinds = new LinkedHashMap<>();
        kinds.put(FIRST_TOP, new String[] {"FIRST", "FULL"});
        kinds.put(FIRST_SHORT, new String[] {"FIRST", "SHORT"});
        kinds.put(FIRST_PLAIN, new String[] {"FIRST", "FULL"});
        kinds.put(BACK_TOLD, new String[] {"RETURNED", "RETURN"});
        kinds.put(BACK_NEVER, new String[] {"RETURNED", "FULL"});
        kinds.put(BACK_SHORT, new String[] {"RETURNED", "SHORT"});
        kinds.forEach((repo, kv) -> assertThat(introductionOn(DEC_9, repo))
                .as("12/9 %s 준비: 구분·분량", repo)
                .containsEntry("entry_kind", kv[0])
                .containsEntry("volume", kv[1]));
        for (String stay : STAYS.subList(0, 4)) {
            assertThat(introductionOn(DEC_9, stay)).as("12/9 %s 준비", stay).containsEntry("entry_kind", "STAYING");
        }
        return top;
    }

    @Test
    @DisplayName(
            "TE-024 시나리오1 (DEC-33, F-012, F-029, F-042): 정기·환영 메일에서 표정은 1위 응원뿐이고, W1은 탑10의 순위별 줍더지에 태그가 없고, W10 소개 기록은 응원·놀람·놀람·안도·안도·안도이며, 다시 왔어요 태그는 메일·W9의 4·5·6번째에만, 메일·W9의 계속 있는 레포에는 그림이 없다")
    void scenario1FacesAndTags() throws Exception {
        scenario1Day();
        subscribeAndVerify(WELCOME_READER);

        SoftAssertions soft = new SoftAssertions();
        List<String> stays = STAYS.subList(0, 4);
        Document daily = Jsoup.parse(dailyMailOn(DEC_9).html());
        Map<String, Seen> dailyRows = mailRows(daily, repos(SCENARIO1, stays));
        assertRows(soft, "12/9 정기 메일", dailyRows, SCENARIO1, true, true);
        assertNothingOn(soft, "12/9 정기 메일", dailyRows, stays);

        Map<String, Seen> welcomeRows =
                mailRows(Jsoup.parse(welcomeMail(WELCOME_READER).html()), repos(SCENARIO1, stays));
        assertRows(soft, "환영 메일(12/9)", welcomeRows, SCENARIO1, true, true);
        assertNothingOn(soft, "환영 메일(12/9)", welcomeRows, stays);

        Document home = open("/").doc();
        assertHomeMoles(soft, home, repos(SCENARIO1, stays));

        Map<String, Seen> w9Rows = archiveRows(open("/archive/" + DEC_9).doc(), repos(SCENARIO1, stays));
        assertRows(soft, "W9 /archive/2026-12-09", w9Rows, SCENARIO1, false, true);
        assertNothingOn(soft, "W9 /archive/2026-12-09", w9Rows, stays);

        for (Expected e : SCENARIO1) {
            Seen seen = introLogRow(open("/repos/" + e.repo()).doc(), "2026년 12월 9일");
            soft.assertThat(seen.face())
                    .as("W10 /repos/%s 소개 기록 2026-12-09 줄 표정 (%d번째, %s)", e.repo(), e.order(), e.what())
                    .isEqualTo(e.logFace());
        }
        soft.assertAll();
    }

    // ── 시나리오 2 ─────────────────────────────────────────────

    @Test
    @DisplayName(
            "TE-024 시나리오2 (DEC-33, F-029, gitjoop-docs#273): 1위가 다시 돌아온 레포인 날 1위는 응원 얼굴에 다시 왔어요 태그, 짧은 소개로 바뀐 다시 돌아온 2위는 표정 없이 태그, 3위는 둘 다 없음(메일·W9), W1은 순위별 줍더지에 태그 없음")
    void scenario2ReturnedFirst() throws Exception {
        String one = "lead/one";
        String two = "lead/two";
        String three = "lead/three";
        data.activeSubscriber(SUBSCRIBER);
        data.successfulSnapshot(
                MISSED_DAY, DailyRunStatus.SEND_MISSED, list(concat(List.of(one), names("missed", "m", 9))));
        runDay(DEC_1, list(concat(List.of(two), names("old", "a", 9))));
        runDay(DEC_9, list(concat(List.of(one, two, three), names("new", "n", 7))), () -> github.givenFailure(two));
        assertThat(introductionOn(DEC_9, one))
                .as("12/9 %s 준비: 마지막 소개일이 없는 다시 돌아온 레포(전체 소개)", one)
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "FULL");
        assertThat(introductionOn(DEC_9, two))
                .as("12/9 %s 준비", two)
                .containsEntry("entry_kind", "RETURNED")
                .containsEntry("volume", "SHORT");

        List<Expected> expected = new ArrayList<>(List.of(
                new Expected(1, one, CHEERING, CHEERING, true, "1위 다시 돌아온 레포(전체 소개)"),
                new Expected(2, two, null, RELIEVED, true, "짧은 소개로 바뀐 다시 돌아온 레포"),
                new Expected(3, three, null, SURPRISED, false, "처음 들어온 레포")));
        List<String> rest = names("new", "n", 7);
        for (int i = 0; i < rest.size(); i++) {
            expected.add(new Expected(i + 4, rest.get(i), null, SURPRISED, false, "처음 들어온 레포"));
        }
        List<String> all = repos(expected, List.of());
        SoftAssertions soft = new SoftAssertions();
        assertRows(soft, "12/9 정기 메일", mailRows(Jsoup.parse(dailyMailOn(DEC_9).html()), all), expected, true, true);
        assertHomeMoles(soft, open("/").doc(), all);
        assertRows(
                soft,
                "W9 /archive/2026-12-09",
                archiveRows(open("/archive/" + DEC_9).doc(), all),
                expected,
                false,
                true);
        soft.assertAll();
    }

    @Test
    @DisplayName("TE-024 시나리오2 (DEC-33): 1위가 계속 있는 레포인 날 정기 메일에 표정이 붙은 줄이 하나도 없다")
    void scenario2StayingFirst() {
        String fresh = "late/fresh";
        data.activeSubscriber(SUBSCRIBER);
        List<String> top = names("keep", "k", 10);
        runDay(DEC_1, list(top));
        List<String> next = new ArrayList<>(top);
        next.set(1, fresh);
        runDay(DEC_2, list(next));
        assertThat(introductionOn(DEC_2, top.getFirst()))
                .as("12/2 1위 %s 준비", top.getFirst())
                .containsEntry("entry_kind", "STAYING");

        String html = dailyMailOn(DEC_2).html();
        Document doc = Jsoup.parse(html);
        assertThat(doc.select("img[src*=mole-09-cheering]").eachAttr("src"))
                .as("12/2 정기 메일(1위 %s 계속 있음)의 응원 그림 주소", top.getFirst())
                .isEmpty();
        assertThat(doc.select("img[alt=" + CHEERING.alt() + "]").eachAttr("src"))
                .as("12/2 정기 메일의 대체 글 '%s'", CHEERING.alt())
                .isEmpty();
        Map<String, Seen> rows = mailRows(doc, next);
        assertThat(rows).as("12/2 정기 메일에 표정·태그가 붙은 줄(2위 %s 포함)", fresh).isEmpty();
    }

    // ── 시나리오 3 ─────────────────────────────────────────────

    @Test
    @DisplayName("TE-024 시나리오3 (DEC-33, F-012): 0개인 날 메일 ② 자리에 빈손 PNG 160×90과 대체 글, W9에 같은 그림의 SVG와 빈 대체 글")
    void scenario3EmptyHanded() throws Exception {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DEC_1, normalDay());
        runDay(DEC_2, normalDay());

        String html = dailyMailOn(DEC_2).html();
        Document mail = Jsoup.parse(html);
        String src = MailLinks.BASE_URL + "/brand/png/mole-12-empty-wide.png";
        Element empty = mail.selectFirst("img[src=" + src + "]");
        assertThat(empty).as("12/2 정기 메일(0개인 날) 빈손 그림 %s", src).isNotNull();
        assertThat(empty.attr("width") + "×" + empty.attr("height"))
                .as("12/2 정기 메일 빈손 그림 크기")
                .isEqualTo("160×90");
        BufferedImage served =
                ImageIO.read(new ByteArrayInputStream(mvc.perform(get("/brand/png/mole-12-empty-wide.png"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray()));
        assertThat(served.getWidth() + "×" + served.getHeight())
                .as("빈손 그림 파일 크기")
                .isEqualTo("320×180");
        assertThat(empty.attr("alt")).as("12/2 정기 메일 빈손 대체 글").isEqualTo("오늘은 빈손이에요");
        String text = mail.body().text();
        assertThat(html.indexOf(src))
                .as("12/2 정기 메일 빈손 그림은 ② 자리(계속 있는 레포 앞)")
                .isGreaterThan(0)
                .isLessThan(html.indexOf("계속 있는 레포"));
        assertThat(text).as("12/2 정기 메일 빈손 안내").contains("오늘은 탑10에 새로 들어온 레포가 없어요");

        Document w9 = open("/archive/" + DEC_2).doc();
        List<Element> moles = w9.select("img[src^=" + WEB_FACE_PREFIX + "]");
        assertThat(moles)
                .as("W9 /archive/2026-12-02 두더지 그림")
                .extracting(e -> e.attr("src") + " alt=\"" + e.attr("alt") + "\"")
                .containsExactly("/brand/svg/mole-12-empty.svg alt=\"\"");
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /** 메일(정기·환영): 카드 표정 그림(머리 160·빈손 뺌)과 태그를 그 그림·태그가 든 항목 칸의 레포로 묶는다. */
    private static Map<String, Seen> mailRows(Document doc, List<String> repos) {
        List<Element> faces = doc.select("img[src^=" + MAIL_FACE_PREFIX + "]").stream()
                .filter(img -> img.attr("src").endsWith("-80.png"))
                .toList();
        return rows(faces, tags(doc), repos, EntryFaceAcceptanceTest::mailItem, "-80.png", MAIL_FACE_PREFIX);
    }

    /** 메일 항목 칸: 그림·태그가 든 순위 줄 표를 품은 {@code <td>}(FE-034, gitjoop-docs#289). */
    private static @Nullable Element mailItem(Element e) {
        Element rankRow = e.closest("table");
        return rankRow == null ? null : rankRow.closest("td");
    }

    /** W1: 탑10이 순위순으로 한 줄씩 있고(판 1~3위, 그다음 4~10위) 줍더지는 순위로만 정해지며 {@code 다시 왔어요} 태그가 없다. */
    private static void assertHomeMoles(SoftAssertions soft, Document home, List<String> top10) {
        List<Element> items = home.select(".home-board li, .home-more li");
        soft.assertThat(items)
                .as("W1(12/9) 줄 = 탑10 순위순")
                .extracting(li -> repoOf(li, top10, "W1 항목"))
                .containsExactlyElementsOf(top10);
        soft.assertThat(items)
                .as("W1(12/9) 순위별 줍더지")
                .extracting(li -> li.select("img").stream()
                        .map(img -> face(img, WEB_FACE_PREFIX, ".svg"))
                        .toList())
                .containsExactlyElementsOf(HOME_MOLES.stream().map(List::of).toList());
        soft.assertThat(tags(home)).as("W1(12/9) '%s' 태그", RETURN_TAG).isEmpty();
    }

    /** W9: 순위 줄(앵커 {@code id}가 있는 {@code li})마다 표정·태그. */
    private static Map<String, Seen> archiveRows(Document doc, List<String> repos) {
        Element main = doc.selectFirst("main");
        assertThat(main).as("W9 main").isNotNull();
        List<Element> faces = main.select("img[src^=" + WEB_FACE_PREFIX + "]");
        return rows(faces, tags(main), repos, EntryFaceAcceptanceTest::anchoredItem, ".svg", WEB_FACE_PREFIX);
    }

    private static @Nullable Element anchoredItem(Element e) {
        for (Element p : e.parents()) {
            if (p.tagName().equals("li") && p.hasAttr("id")) {
                return p;
            }
        }
        return null;
    }

    /** W10 소개 기록에서 그 날짜 줄의 표정. */
    private static Seen introLogRow(Document doc, String dateLabel) {
        List<Element> rows =
                doc.select("li:containsOwn(" + dateLabel + "), li:has(*:containsOwn(" + dateLabel + "))").stream()
                        .filter(li -> li.selectFirst("img[src^=" + WEB_FACE_PREFIX + "]") != null)
                        .toList();
        assertThat(rows).as("W10 소개 기록 %s 줄", dateLabel).hasSize(1);
        Element img = rows.getFirst().selectFirst("img[src^=" + WEB_FACE_PREFIX + "]");
        return new Seen(
                face(img, WEB_FACE_PREFIX, ".svg"), tags(rows.getFirst()).size());
    }

    private static List<Element> tags(Element root) {
        return root.select("*:matchesOwn(^" + RETURN_TAG + "$)");
    }

    private static Map<String, Seen> rows(
            List<Element> faces,
            List<Element> tags,
            List<String> repos,
            Function<Element, @Nullable Element> rowOf,
            String suffix,
            String prefix) {
        Map<String, Face> faceByRepo = new LinkedHashMap<>();
        for (Element img : faces) {
            String repo = repoOf(rowOf.apply(img), repos, img.attr("src"));
            Face previous = faceByRepo.put(repo, face(img, prefix, suffix));
            assertThat(previous).as("%s 줄의 표정은 하나 (%s)", repo, img.attr("src")).isNull();
        }
        Map<String, Integer> tagsByRepo = new LinkedHashMap<>();
        for (Element tag : tags) {
            tagsByRepo.merge(repoOf(rowOf.apply(tag), repos, "태그 " + RETURN_TAG), 1, Integer::sum);
        }
        Map<String, Seen> seen = new LinkedHashMap<>();
        faceByRepo.forEach((repo, f) -> seen.put(repo, new Seen(f, tagsByRepo.getOrDefault(repo, 0))));
        tagsByRepo.forEach((repo, n) -> seen.putIfAbsent(repo, new Seen(null, n)));
        return seen;
    }

    private static Face face(Element img, String prefix, String suffix) {
        String src = img.attr("src");
        assertThat(src).as("표정 그림 주소").startsWith(prefix).endsWith(suffix);
        return new Face("mole-" + src.substring(prefix.length(), src.length() - suffix.length()), img.attr("alt"));
    }

    private static String repoOf(@Nullable Element row, List<String> repos, String what) {
        assertThat(row).as("%s가 든 줄", what).isNotNull();
        String text = row.text();
        String id = row.id();
        List<String> found = repos.stream()
                .filter(r -> text.contains(r) || id.equals(r.replace("/", "--")))
                .toList();
        assertThat(found).as("%s가 든 줄의 레포 (줄 글: %s)", what, text).hasSize(1);
        return found.getFirst();
    }

    /** 기대 줄을 순서대로 본다: 카드 표정(그림 파일·대체 글, 1위 말고는 없음)과 태그. {@code faces}가 거짓이면 표정은 보지 않는다(W9). */
    private static void assertRows(
            SoftAssertions soft,
            String where,
            Map<String, Seen> rows,
            List<Expected> expected,
            boolean faces,
            boolean tags) {
        if (faces) {
            soft.assertThat(rows.entrySet().stream()
                            .filter(e -> e.getValue().face() != null)
                            .map(Map.Entry::getKey)
                            .toList())
                    .as("%s 표정이 붙은 줄(문서 순서)", where)
                    .containsExactlyElementsOf(expected.stream()
                            .filter(e -> e.cardFace() != null)
                            .map(Expected::repo)
                            .toList());
        }
        for (Expected e : expected) {
            Seen seen = rows.getOrDefault(e.repo(), new Seen(null, 0));
            if (faces) {
                soft.assertThat(seen.face())
                        .as("%s %d번째(%s %s) 표정 그림 파일·대체 글", where, e.order(), e.repo(), e.what())
                        .isEqualTo(e.cardFace());
            }
            if (tags) {
                soft.assertThat(seen.tags())
                        .as("%s %d번째(%s %s) '%s' 태그 수", where, e.order(), e.repo(), e.what(), RETURN_TAG)
                        .isEqualTo(e.tag() ? 1 : 0);
            }
        }
    }

    private static void assertNothingOn(SoftAssertions soft, String where, Map<String, Seen> rows, List<String> stays) {
        for (String stay : stays) {
            soft.assertThat(rows.get(stay))
                    .as("%s 계속 있는 레포 %s 줄에는 표정 그림·태그가 없다", where, stay)
                    .isNull();
        }
    }

    private static List<String> repos(List<Expected> expected, List<String> more) {
        List<String> all = new ArrayList<>(expected.stream().map(Expected::repo).toList());
        all.addAll(more);
        return all;
    }

    @SafeVarargs
    private static List<String> concat(List<String>... parts) {
        List<String> all = new ArrayList<>();
        for (List<String> part : parts) {
            all.addAll(part);
        }
        return all;
    }
}
