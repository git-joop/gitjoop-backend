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
 * <p>직전 순위는 실제 선별 단계가 직전 성공 수집에서 채운다. 그래서 전날을 실제 하루 배치로 먼저 돌리고, 다음 날 목록의 일부를 직전 수집에 없던
 * 레포로 바꾼다.
 */
class MoleFaceAcceptanceTest extends DesignAcceptanceSupport {

    private static final LocalDate DAY1 = LocalDate.of(2026, 11, 25);
    private static final LocalDate DAY2 = LocalDate.of(2026, 11, 26);

    static final String HAPPY = "mole-face-happy-240.png";
    static final String SURPRISED = "mole-face-surprised-240.png";
    static final String BASIC = "mole-face-basic-240.png";

    /** 메일 탑10 항목 하나의 표정: 그림 파일, 대체 글, 항목의 글자. */
    record Face(String file, String alt, String cardText) {}

    @Test
    void 기준8_직전_성공_수집이_있는_날_1위는_웃는_얼굴_새로_들어온_레포는_놀란_얼굴_나머지는_기본_얼굴이다() {
        data.activeSubscriber(SUBSCRIBER);
        runDay(DAY1, normalDay());
        List<TrendingItem> day2 = secondDay();
        runDay(DAY2, day2);

        List<Face> faces = mailFaces(dailyMailOn(DAY2).html());

        assertThat(faces).as("[기준8] 탑10 표정 10개").hasSize(10);
        for (int rank = 1; rank <= 10; rank++) {
            Face face = faces.get(rank - 1);
            String repo = day2.get(rank - 1).fullName();
            assertThat(face.cardText())
                    .as("[기준8] %d번째 항목은 %d위 %s", rank, rank, repo)
                    .contains(repo);
            if (rank == 1) {
                assertThat(face).as("[기준8] 1위(직전 수집에 없던 레포여도) = 웃는 얼굴").isEqualTo(face(HAPPY, "1위", face));
            } else if (rank == 3 || rank == 7) {
                assertThat(face)
                        .as("[기준8] %d위 %s (직전 수집에 없음) = 놀란 얼굴", rank, repo)
                        .isEqualTo(face(SURPRISED, "새로 들어온 레포", face));
            } else {
                assertThat(face)
                        .as("[기준8] %d위 %s (직전 수집에 있음) = 기본 얼굴", rank, repo)
                        .isEqualTo(face(BASIC, "두더지", face));
            }
        }
    }

    @Test
    void 기준8_첫_성공_수집한_날은_1위만_웃는_얼굴이고_나머지는_모두_기본_얼굴이다() {
        data.activeSubscriber(SUBSCRIBER);
        data.failedSnapshot(DAY1.minusDays(1), "HTTP 503");
        runDay(DAY1, normalDay());

        List<Face> faces = mailFaces(dailyMailOn(DAY1).html());

        assertThat(faces).as("[기준8] 탑10 표정 10개").hasSize(10);
        assertThat(faces.getFirst()).as("[기준8] 1위 = 웃는 얼굴").isEqualTo(face(HAPPY, "1위", faces.getFirst()));
        assertThat(faces.subList(1, 10))
                .as("[기준8] 2~10위 = 기본 얼굴 (처음 들어온 레포를 가릴 수 없음)")
                .allSatisfy(f -> assertThat(f).isEqualTo(face(BASIC, "두더지", f)));
    }

    // ── 도우미 ──────────────────────────────────────────────────

    /**
     * 둘째 날 목록: 1·3·7위는 직전 수집에 없던 새 레포, 5위는 직전 수집 15위였던 레포(탑10 밖에서 올라옴), 나머지는 전날과 같은 레포.
     */
    static List<TrendingItem> secondDay() {
        List<TrendingItem> items = new ArrayList<>(dayWithNewRepos(1, 3, 7));
        items.set(4, TrendingFixtures.item(5, "owner15/repo15"));
        items.set(14, TrendingFixtures.item(15, "owner5/repo5"));
        return List.copyOf(items);
    }

    /** 정기 메일 탑10 표정 그림(머리의 졸린 얼굴 뺌)을 순서대로. */
    static List<Face> mailFaces(String html) {
        String prefix = MailLinks.BASE_URL + "/brand/png/mole-face-";
        List<Face> faces = new ArrayList<>();
        for (Element img : Jsoup.parse(html).select("img")) {
            String src = img.attr("src");
            if (!src.startsWith(prefix) || src.endsWith("sleepy-240.png")) {
                continue;
            }
            Element card = img.closest("table");
            assertThat(card).as("표정이 든 항목 표").isNotNull();
            faces.add(new Face(src.substring(src.lastIndexOf('/') + 1), img.attr("alt"), card.text()));
        }
        return faces;
    }

    private static Face face(String file, String alt, Face actual) {
        return new Face(file, alt, actual.cardText());
    }
}
