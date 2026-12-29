package com.gitjoop.acceptance.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.view.admin.AdminHeaderView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import com.gitjoop.core.view.admin.AdminNotice;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** BE-151: 앱 전체와 실제 DB로 본 문의 보기 (F-062). */
@ExtendWith(OutputCaptureExtension.class)
class AdminInquiryAcceptanceTest extends AdminAcceptanceSupport {

    static final String SECRET = "secretcontent0101234";

    @Autowired
    InquiryService inquiries;

    /** 받는 개수 제한에 걸리지 않게 행을 바로 넣는다. */
    void givenInquiries(int count) {
        for (int i = 0; i < count; i++) {
            jdbc.update(
                    "insert into inquiry (kind, content, received_at) values ('BUG', ?, ?)",
                    SECRET + " " + i,
                    Timestamp.from(clock.instant()));
        }
    }

    static String unchecked(Page page) {
        return page.model("admin", AdminHeaderView.class).uncheckedInquiries();
    }

    static List<Long> ids(Page page) {
        return page.model("inquiries", AdminInquiryListView.class).rows().stream()
                .map(AdminInquiryRowView::id)
                .toList();
    }

    @Test
    @DisplayName("F-062: 확인하지 않은 문의 수가 모든 관리 화면의 모델에 있고 0건이면 null이다")
    void uncheckedCountOnEveryAdminScreen() throws Exception {
        givenNormalDay();
        LocalDate day = LocalDate.of(2026, 11, 24);
        runBatch(day);
        String runUrl = "/admin/runs/" + day;
        List<String> screens = List.of(
                "/admin",
                "/admin/runs",
                runUrl,
                runUrl + "/repos/" + repoOf(1) + "/input",
                "/admin/settings",
                "/admin/repos",
                "/admin/repos/" + repoOf(1),
                "/admin/inquiries");
        for (String path : screens) {
            Page page = adminGet(path);
            assertThat(page.status()).as(path).isEqualTo(200);
            assertThat(unchecked(page)).as(path).isNull();
        }

        givenInquiries(2);

        for (String path : screens) {
            assertThat(unchecked(adminGet(path))).as(path).isEqualTo("2");
        }
    }

    @Test
    @DisplayName("F-062: 확인하면 저장되고 수가 1 줄고, 취소하면 되돌아오며, 보던 거르기와 쪽으로 돌아간다")
    void checkAndUncheck(CapturedOutput output) throws Exception {
        givenInquiries(21);
        assertThat(ids(adminGet("/admin/inquiries?filter=unchecked&page=2"))).containsExactly(1L);

        Page redirect = adminPost("/admin/inquiries/1/checked", "checked", "true", "filter", "unchecked", "page", "2");
        assertThat(redirect.location())
                .isEqualTo("/admin/inquiries?filter=unchecked&page=2&notice=INQUIRY_CHECKED#inquiry-1");
        Page checked = follow(redirect);
        assertThat(checked.status()).isEqualTo(200);
        assertThat(checked.model().get("notice")).isEqualTo(AdminNotice.INQUIRY_CHECKED);
        assertThat(checked.html()).contains("문의를 확인함으로 표시했어요.").contains(SECRET);
        assertThat(ids(checked)).hasSize(20).doesNotContain(1L);
        assertThat(unchecked(checked)).isEqualTo("20");
        assertThat(count("select count(*) from inquiry where id = 1 and checked_at is not null"))
                .isEqualTo(1);

        Page unchecked = follow(adminPost("/admin/inquiries/1/checked", "checked", "false"));
        assertThat(unchecked(unchecked)).isEqualTo("21");
        assertThat(count("select count(*) from inquiry where checked_at is not null"))
                .isZero();
        assertThat(output.getAll()).doesNotContain(SECRET);
    }

    @Test
    @DisplayName("F-062: 1년 지난 문의는 확인 여부와 상관없이 지워지고, 지워진 번호는 404다")
    void expiredInquiriesAreDeletedEvenIfChecked(CapturedOutput output) throws Exception {
        givenInquiries(2);
        assertThat(adminPost("/admin/inquiries/1/checked", "checked", "true").status())
                .isEqualTo(303);
        clock.advance(Duration.ofDays(366));
        givenInquiries(1);

        assertThat(inquiries.deleteExpired()).isEqualTo(2);

        assertThat(ids(adminGet("/admin/inquiries"))).containsExactly(3L);
        assertThat(adminPost("/admin/inquiries/1/checked", "checked", "true").status())
                .isEqualTo(404);
        assertThat(output.getAll()).doesNotContain(SECRET);
    }
}
