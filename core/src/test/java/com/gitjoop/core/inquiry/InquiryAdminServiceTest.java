package com.gitjoop.core.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.gitjoop.core.CoreTestApplication;
import com.gitjoop.core.port.VerificationMailPort;
import com.gitjoop.core.port.WelcomeMailPort;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.InquiryKind;
import com.gitjoop.core.view.PageLinkView;
import com.gitjoop.core.view.PagerView;
import com.gitjoop.core.view.admin.AdminInquiryFilterView;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminInquiryRowView;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** BE-151 수용 기준: 문의 목록·거르기·쪽·확인 표시 (F-062, 02-architecture.md §6.5 A9). 실제 postgres:18을 쓴다. */
@SpringBootTest(
        classes = CoreTestApplication.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS,
            "spring.jpa.hibernate.ddl-auto=validate"
        })
@Import({PostgresContainerConfiguration.class, InquiryAdminServiceTest.Fakes.class})
class InquiryAdminServiceTest {

    /** 2026-12-29 14:20 KST */
    static final Instant NOW = Instant.parse("2026-12-29T05:20:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class Fakes {
        @Bean
        VerificationMailPort verificationMail() {
            return mock(VerificationMailPort.class);
        }

        @Bean
        WelcomeMailPort welcomeMail() {
            return mock(WelcomeMailPort.class);
        }
    }

    @Autowired
    InquiryRepository inquiries;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    final MutableClock clock = new MutableClock(NOW);
    InquiryAdminService service;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        service = new InquiryAdminService(inquiries, clock);
    }

    void insert(int count, InquiryKind kind) {
        for (int i = 0; i < count; i++) {
            inquiries.save(new Inquiry(kind, "글", NOW));
        }
    }

    boolean setChecked(long id, boolean checked) {
        return Boolean.TRUE.equals(
                new TransactionTemplate(transactionManager).execute(status -> service.setChecked(id, checked)));
    }

    Instant checkedAt(long id) {
        return inquiries.findById(id).orElseThrow().getCheckedAt();
    }

    static List<Long> ids(AdminInquiryListView list) {
        return list.rows().stream().map(AdminInquiryRowView::id).toList();
    }

    static List<Long> down(long from, long to) {
        return LongStream.iterate(from, n -> n >= to, n -> n - 1).boxed().toList();
    }

    @Test
    void 줄에는_번호와_KST_받은_시각과_종류와_내용_전체와_상태가_있다() {
        inquiries.save(new Inquiry(InquiryKind.OPINION, "첫 줄\n<b>둘째</b>", NOW));

        assertThat(service.list(null, null).rows())
                .containsExactly(new AdminInquiryRowView(
                        1,
                        "inquiry-1",
                        "12/29 14:20",
                        "의견",
                        "첫 줄\n<b>둘째</b>",
                        false,
                        "확인 안 함",
                        "/admin/inquiries/1/checked"));

        setChecked(1, true);
        assertThat(service.list(null, null).rows()).singleElement().satisfies(row -> {
            assertThat(row.checked()).isTrue();
            assertThat(row.checkedLabel()).isEqualTo("확인함");
        });
    }

    @Test
    void 번호_큰_것부터_20건씩이고_21건이면_2쪽이다() {
        insert(20, InquiryKind.BUG);
        assertThat(service.list(null, null).pager()).isNull();

        insert(1, InquiryKind.BUG);
        AdminInquiryListView first = service.list(null, null);
        assertThat(ids(first)).isEqualTo(down(21, 2));
        assertThat(first.page()).isEqualTo(1);
        assertThat(first.pager())
                .isEqualTo(new PagerView(
                        null,
                        "/admin/inquiries?page=2",
                        List.of(
                                new PageLinkView("1", "/admin/inquiries", true),
                                new PageLinkView("2", "/admin/inquiries?page=2", false))));
        assertThat(ids(service.list(null, "2"))).containsExactly(1L);
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {"null, 1", "'', 1", "abc, 1", "-3, 1", "0, 1", "2, 2", "3, 2", "99999999999999, 2"})
    void 틀린_쪽은_1쪽이고_마지막보다_크면_마지막_쪽이다(String page, int expected) {
        insert(21, InquiryKind.BUG);

        assertThat(service.list("bug", page).page()).isEqualTo(expected);
        assertThat(ids(service.list("bug", page))).hasSize(expected == 1 ? 20 : 1);
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "null, '', 전체, 5 4 3 2 1",
                "'', '', 전체, 5 4 3 2 1",
                "spam, '', 전체, 5 4 3 2 1",
                "BUG, '', 전체, 5 4 3 2 1",
                "unchecked, unchecked, 확인 안 함, 5 3 1",
                "bug, bug, 오류 신고, 2 1",
                "opinion, opinion, 의견, 3",
                "other, other, 기타, 5 4"
            })
    void 거르기_다섯_가지가_맞고_모르는_값은_전체다(String filter, String value, String label, String expected) {
        insert(2, InquiryKind.BUG);
        insert(1, InquiryKind.OPINION);
        insert(2, InquiryKind.OTHER);
        setChecked(2, true);
        setChecked(4, true);

        AdminInquiryListView list = service.list(filter, null);

        assertThat(ids(list).stream().map(String::valueOf)).containsExactly(expected.split(" "));
        assertThat(list.filter()).isEqualTo(value);
        assertThat(list.filters())
                .filteredOn(AdminInquiryFilterView::current)
                .extracting(AdminInquiryFilterView::label)
                .containsExactly(label);
        assertThat(list.filters())
                .extracting(f -> f.label() + " " + f.url())
                .containsExactly(
                        "전체 /admin/inquiries",
                        "확인 안 함 /admin/inquiries?filter=unchecked",
                        "오류 신고 /admin/inquiries?filter=bug",
                        "의견 /admin/inquiries?filter=opinion",
                        "기타 /admin/inquiries?filter=other");
    }

    @ParameterizedTest
    @CsvSource({"unchecked", "bug"})
    void 거른_목록도_20건씩이고_쪽_링크에_거르기가_남는다(String filter) {
        insert(1, InquiryKind.OTHER);
        insert(21, InquiryKind.BUG);
        setChecked(1, true);

        AdminInquiryListView second = service.list(filter, "2");

        assertThat(ids(second)).containsExactly(2L);
        assertThat(second.pager())
                .isEqualTo(new PagerView(
                        "/admin/inquiries?filter=" + filter,
                        null,
                        List.of(
                                new PageLinkView("1", "/admin/inquiries?filter=" + filter, false),
                                new PageLinkView("2", "/admin/inquiries?filter=" + filter + "&page=2", true))));
    }

    @Test
    void 확인하면_시각이_저장되고_다시_확인해도_처음_시각이_남고_취소하면_비워진다() {
        insert(2, InquiryKind.BUG);

        assertThat(setChecked(1, true)).isTrue();
        assertThat(checkedAt(1)).isEqualTo(NOW);
        assertThat(checkedAt(2)).isNull();

        clock.advance(Duration.ofHours(1));
        assertThat(setChecked(1, true)).isTrue();
        assertThat(checkedAt(1)).isEqualTo(NOW);

        assertThat(setChecked(1, false)).isTrue();
        assertThat(checkedAt(1)).isNull();
        assertThat(setChecked(1, false)).as("이미 취소한 것").isTrue();

        assertThat(setChecked(1, true)).isTrue();
        assertThat(checkedAt(1)).isEqualTo(NOW.plus(Duration.ofHours(1)));
    }

    @Test
    void 없는_번호는_거짓이다() {
        assertThat(setChecked(99, true)).isFalse();
        assertThat(setChecked(99, false)).isFalse();
    }

    @Test
    void 확인하지_않은_수는_확인하면_줄고_취소하면_늘며_0건이면_null이다() {
        assertThat(service.uncheckedCount()).isNull();
        insert(2, InquiryKind.BUG);
        assertThat(service.uncheckedCount()).isEqualTo("2");
        setChecked(1, true);
        assertThat(service.uncheckedCount()).isEqualTo("1");
        setChecked(2, true);
        assertThat(service.uncheckedCount()).isNull();
        setChecked(2, false);
        assertThat(service.uncheckedCount()).isEqualTo("1");
    }

    @Test
    void 마지막_쪽의_한_건을_확인해도_남은_마지막_쪽이_나온다() {
        insert(21, InquiryKind.BUG);
        assertThat(ids(service.list("unchecked", "2"))).containsExactly(1L);

        setChecked(1, true);

        AdminInquiryListView list = service.list("unchecked", "2");
        assertThat(list.page()).isEqualTo(1);
        assertThat(ids(list)).isEqualTo(down(21, 2));
        assertThat(service.list("opinion", "2").rows()).isEmpty();
    }

    /** 배포 중에 도는 BE-148 코드는 {@code checked_at}을 모른 채 네 칸으로 저장한다. */
    @Test
    void 새_칸을_모르는_저장도_되고_확인하지_않은_문의다() {
        jdbc.update("insert into inquiry (kind, content, received_at) values ('BUG', '글', now())");

        assertThat(service.uncheckedCount()).isEqualTo("1");
    }

    @Test
    void 확인하지_않은_문의만_담은_색인이_있다() {
        assertThat(jdbc.queryForList("select indexdef from pg_indexes where tablename = 'inquiry'", String.class))
                .anySatisfy(index -> assertThat(index).endsWith("(id) WHERE (checked_at IS NULL)"));
    }
}
