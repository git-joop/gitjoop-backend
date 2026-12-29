package com.gitjoop.web.admin;

import static com.gitjoop.web.admin.access.AdminRequests.admin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.sample.AdminSamples;
import com.gitjoop.core.view.admin.AdminInquiryListView;
import com.gitjoop.core.view.admin.AdminNotice;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/** BE-151 수용 기준: 관리 페이지 문의 화면(A9)과 확인 표시 경로 (02-architecture.md §6.5). */
@WebSliceTest
@ExtendWith(OutputCaptureExtension.class)
class AdminInquiryControllerTest {

    static final String HOST = "localhost";
    static final String ORIGIN = "http://localhost";
    static final String SECRET = "비밀내용-010-1234-5678";

    @Autowired
    MockMvc mvc;

    @Autowired
    RequestMappingHandlerMapping mappings;

    @Autowired
    AdminQueryService admin;

    @Autowired
    InquiryAdminService inquiries;

    final AdminSamples.AdminScreen<AdminInquiryListView> sample =
            new AdminSamples("https://gitjoop.test").adminInquiries("list");

    @BeforeEach
    void stubCommon() {
        given(admin.header()).willReturn(sample.admin());
        given(inquiries.list(any(), any())).willReturn(sample.model());
        given(inquiries.setChecked(anyLong(), anyBoolean())).willReturn(true);
    }

    static MockHttpServletRequestBuilder adminGet(String path) {
        return admin(get(path), HOST);
    }

    static MockHttpServletRequestBuilder adminPost(String path) {
        return admin(post(path), HOST).header(HttpHeaders.ORIGIN, ORIGIN);
    }

    @Test
    void 목록은_거르기와_쪽을_그대로_넘기고_머리와_안내와_화면_값을_담는다() throws Exception {
        mvc.perform(adminGet("/admin/inquiries")
                        .param("filter", "bug")
                        .param("page", "2")
                        .param("notice", "INQUIRY_CHECKED"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/inquiries"))
                .andExpect(model().attribute("inquiries", sample.model()))
                .andExpect(model().attribute("admin", sample.admin()))
                .andExpect(model().attribute("notice", AdminNotice.INQUIRY_CHECKED));
        verify(inquiries).list("bug", "2");
    }

    @Test
    void 내용은_글자_그대로이고_줄바꿈이_남으며_줄마다_앵커가_있다() throws Exception {
        String html = mvc.perform(adminGet("/admin/inquiries").param("notice", "INQUIRY_CHECKED"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        Document doc = Jsoup.parse(html);
        assertThat(doc.title()).isEqualTo("문의 · 관리 · 깃줍");
        assertThat(doc.select("p.notice--success").text()).isEqualTo("문의를 확인함으로 표시했어요.");
        assertThat(doc.select("script, pre *")).isEmpty();
        for (var row : sample.model().rows()) {
            assertThat(doc.select("tr#" + row.anchorId() + " pre"))
                    .singleElement()
                    .satisfies(pre -> assertThat(pre.wholeText()).isEqualTo(row.content()));
        }
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                "true, unchecked, 2, /admin/inquiries?filter=unchecked&page=2&notice=INQUIRY_CHECKED#inquiry-37",
                "false, bug, 1, /admin/inquiries?filter=bug&notice=INQUIRY_UNCHECKED#inquiry-37",
                "true, '', 3, /admin/inquiries?page=3&notice=INQUIRY_CHECKED#inquiry-37",
                "true, null, null, /admin/inquiries?notice=INQUIRY_CHECKED#inquiry-37",
                "true, 'x&notice=y#z', '1#z', /admin/inquiries?notice=INQUIRY_CHECKED#inquiry-37"
            })
    void 표시하면_303으로_보던_거르기와_쪽의_그_줄에_간다(String checked, String filter, String page, String location) throws Exception {
        MockHttpServletRequestBuilder request =
                adminPost("/admin/inquiries/37/checked").param("checked", checked);
        if (filter != null) {
            request.param("filter", filter).param("page", page);
        }

        mvc.perform(request)
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, location));
        verify(inquiries).setChecked(37, Boolean.parseBoolean(checked));
    }

    @Test
    void 없는_번호는_404다() throws Exception {
        given(inquiries.setChecked(99, true)).willReturn(false);

        for (String id : new String[] {"99", "abc", "99999999999999999999"}) {
            mvc.perform(adminPost("/admin/inquiries/" + id + "/checked").param("checked", "true"))
                    .andExpect(status().isNotFound());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "yes", "TRUE", "1"})
    void checked가_true_false가_아니면_400이고_표시하지_않는다(String checked) throws Exception {
        mvc.perform(adminPost("/admin/inquiries/37/checked").param("checked", checked))
                .andExpect(status().isBadRequest());
        mvc.perform(adminPost("/admin/inquiries/37/checked")).andExpect(status().isBadRequest());
        verifyNoInteractions(inquiries);
    }

    @Test
    void 다른_Origin은_403이고_일반_포트는_404이며_부르지_않는다() throws Exception {
        mvc.perform(admin(post("/admin/inquiries/37/checked"), HOST)
                        .header(HttpHeaders.ORIGIN, "https://evil.test")
                        .param("checked", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(admin(post("/admin/inquiries/37/checked"), HOST).param("checked", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/inquiries/37/checked")
                        .header(HttpHeaders.HOST, "localhost:8080")
                        .header(HttpHeaders.ORIGIN, "http://localhost:8080")
                        .param("checked", "true"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/admin/inquiries").header(HttpHeaders.HOST, "localhost:8080"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(inquiries);
    }

    @Test
    void 조회나_표시가_실패하면_500이고_로그에_번호와_클래스_이름만_남는다(CapturedOutput output) throws Exception {
        RuntimeException failure = new IllegalStateException(SECRET, new IllegalArgumentException(SECRET));
        given(inquiries.list(any(), any())).willThrow(failure);
        given(inquiries.setChecked(37, true)).willThrow(failure);

        mvc.perform(adminGet("/admin/inquiries")).andExpect(status().isInternalServerError());
        mvc.perform(adminPost("/admin/inquiries/37/checked").param("checked", "true"))
                .andExpect(status().isInternalServerError());

        assertThat(output.getAll())
                .contains("문의 목록을 읽지 못함: IllegalStateException ← IllegalArgumentException")
                .contains("문의 확인 표시를 저장하지 못함: inquiryId=37, error=IllegalStateException ← IllegalArgumentException")
                .doesNotContain(SECRET);
    }

    @Test
    void 문의_경로는_목록과_확인_표시_둘뿐이다() {
        Stream<String> routes = mappings.getHandlerMethods().keySet().stream()
                .flatMap(info -> info.getPatternValues().stream()
                        .filter(path -> path.startsWith("/admin/inquiries"))
                        .map(path -> Arrays.toString(info.getMethodsCondition().getMethods().stream()
                                        .map(RequestMethod::name)
                                        .toArray())
                                + " " + path));

        assertThat(routes).containsExactlyInAnyOrder("[GET] /admin/inquiries", "[POST] /admin/inquiries/{id}/checked");
    }
}
