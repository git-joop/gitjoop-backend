package com.gitjoop.acceptance.design;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.acceptance.support.MailLinks;
import com.gitjoop.acceptance.support.TrendingFixtures;
import com.gitjoop.batch.collect.TrendingItem;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

/**
 * TE-014 기준 8: 정기 메일 탑10의 두더지 표정 (DEC-33, DESIGN.md §5.2·§8.1).
 *
 * <p>06 §6-2(BE-103, DEC-43): 표정은 새로 들어온 레포가 1위일 때 그 카드에만 응원 얼굴로 붙는다. 2~10위의 새로 들어온 레포와 계속 있는 레포에는 표정
 * 그림이 없다. 전에는 처음 들어온 레포에 놀람, 다시 돌아온 레포에 안도가 붙었다.
 *
 * <p>구분은 실제 선별 단계가 탑10 이력으로 정한다. 그래서 전날을 실제 하루 배치로 먼저 돌리고, 다음 날 목록의 일부를 직전 탑10에 없던 레포로 바꾼다.
 */
class MoleFaceAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    static final String CHEERING = "mole-09-cheering-80.png";

    /** 메일 탑10 항목 하나의 표정: 그림 파일, 대체 글, 항목의 글자. */
    record Face(String file, String alt, String cardText) {}

    @Test
    void 기준8_직전_탑10이_있는_날_표정은_1위_응원_하나이고_다른_새_레포와_계속_있는_레포에는_없다() {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY1, normalDay());
        List<TrendingItem> day2 = secondDay();
        runDay(DAY2, day2);

        String html = dailyMailOn(DAY2).html();
        List<Face> faces = mailFaces(html);

        assertThat(Jsoup.parse(html).text())
                .as("[기준8] 계속 있는 레포도 탑10에 실린다(표정만 없음)")
                .contains(
                        day2.subList(0, 10).stream().map(TrendingItem::fullName).toList());
        assertThat(faces).as("[기준8] 새로 들어온 레포 4개(1·3·5·7위) 중 표정은 1위에만").hasSize(1);
        Face face = faces.getFirst();
        assertThat(face.cardText())
                .as("[기준8] 표정이 붙은 항목은 1위")
                .contains(day2.getFirst().fullName());
        assertThat(face).as("[기준8] 1위(직전 탑10에 없던 레포) = 응원 얼굴").isEqualTo(face(CHEERING, "오늘의 1위", face));
    }

    @Test
    void 기준8_첫_성공_수집한_날도_표정은_1위_응원_하나뿐이다() {
        data.activeSubscriber(SUBSCRIBER);
        data.failedSnapshot(DAY1.minusDays(1), "HTTP 503");
        runDay(DAY1, normalDay());

        List<Face> faces = mailFaces(dailyMailOn(DAY1).html());

        assertThat(faces).as("[기준8] 탑10 표정 1개").hasSize(1);
        assertThat(faces.getFirst()).as("[기준8] 1위 = 응원 얼굴").isEqualTo(face(CHEERING, "오늘의 1위", faces.getFirst()));
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /**
     * 둘째 날 목록: 1·3·7위는 직전 수집에 없던 새 레포, 5위는 직전 수집 15위였던 레포(탑10 밖에서 올라와 처음 들어온 레포), 나머지는 전날과
     * 같은 레포(계속 있는 레포).
     */
    static List<TrendingItem> secondDay() {
        List<TrendingItem> items = new ArrayList<>(dayWithNewRepos(1, 3, 7));
        items.set(4, TrendingFixtures.item(5, "owner15/repo15"));
        items.set(14, TrendingFixtures.item(15, "owner5/repo5"));
        return List.copyOf(items);
    }

    /** 정기 메일 탑10 표정 그림(머리의 졸린 얼굴 뺌)을 순서대로. */
    static List<Face> mailFaces(String html) {
        String prefix = MailLinks.BASE_URL + "/brand/png/mole-";
        List<Face> faces = new ArrayList<>();
        for (Element img : Jsoup.parse(html).select("img")) {
            String src = img.attr("src");
            if (!src.startsWith(prefix) || src.endsWith("-160.png")) {
                continue;
            }
            Element rankRow = img.closest("table");
            assertThat(rankRow).as("표정이 든 순위 줄 표").isNotNull();
            Element card = rankRow.closest("td");
            assertThat(card).as("순위 줄을 품은 항목 칸").isNotNull();
            faces.add(new Face(src.substring(src.lastIndexOf('/') + 1), img.attr("alt"), card.text()));
        }
        return faces;
    }

    private static Face face(String file, String alt, Face actual) {
        return new Face(file, alt, actual.cardText());
    }
}
