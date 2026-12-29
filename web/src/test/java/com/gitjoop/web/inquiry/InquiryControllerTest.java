package com.gitjoop.web.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.view.InquiryError;
import com.gitjoop.core.view.InquiryForm;
import com.gitjoop.core.view.InquiryKind;
import com.gitjoop.core.view.PageMeta;
import com.gitjoop.web.WebSliceTest;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.server.ResponseStatusException;

/** BE-148 수용 기준: 문의 경로의 응답 코드와 meta (02-architecture.md §4.7·§6.1·§6.2). */
@WebSliceTest
@ActiveProfiles("dev")
@ExtendWith(OutputCaptureExtension.class)
class InquiryControllerTest {

    static final String DESCRIPTION = "GitHub 탑10에 새로 올라온 저장소가 뭘 하는 건지, 왜 뜨는지 한국어로 풀어 매일 아침 8시에 메일로 보내 드려요.";
    static final PageMeta CONTACT_META =
            new PageMeta("문의하기 · 깃줍", "문의하기", DESCRIPTION, false, "https://gitjoop.test/contact");
    static final PageMeta SENT_META = new PageMeta("잘 받았어요 · 깃줍", "잘 받았어요", DESCRIPTION, true, null);
    static final String SECRET = "비밀내용-010-1234-5678";

    @Autowired
    MockMvc mvc;

    @Autowired
    InquiryService inquiries;

    @Test
    void 문의_페이지는_빈_폼이고_검색에_나온다() throws Exception {
        Document page = Jsoup.parse(mvc.perform(get("/contact"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/contact"))
                .andExpect(model().attribute("inquiry", InquiryForm.blank()))
                .andExpect(model().attribute("meta", CONTACT_META))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));

        assertThat(page.select("form[method=post]").attr("action")).isEqualTo("/contact");
        assertThat(page.select("input[name=kind]").eachAttr("value")).containsExactly("bug", "opinion", "other");
        assertThat(page.select("input[name=kind][checked]").eachAttr("value")).containsExactly("bug");
        assertThat(page.select("meta[name=robots]")).isEmpty();
        verifyNoInteractions(inquiries);
    }

    @Test
    void 보낸_뒤_화면은_noindex이고_기준_주소가_없다() throws Exception {
        mvc.perform(get("/contact/sent"))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/contact-sent"))
                .andExpect(model().attribute("meta", SENT_META));
    }

    @Test
    void 받은_문의는_303으로_보낸_뒤_화면에_간다() throws Exception {
        given(inquiries.receive("opinion", " 글 ", "")).willReturn(Optional.empty());

        mvc.perform(post("/contact")
                        .param("kind", "opinion")
                        .param("content", " 글 ")
                        .param("website", ""))
                .andExpect(status().isSeeOther())
                .andExpect(redirectedUrl("/contact/sent"));
        verify(inquiries).receive("opinion", " 글 ", "");
    }

    @Test
    void 칸이_하나도_없어도_서비스가_판단한다() throws Exception {
        given(inquiries.receive(null, null, null)).willReturn(Optional.empty());
        mvc.perform(post("/contact")).andExpect(status().isSeeOther());
    }

    @ParameterizedTest
    @CsvSource({"EMPTY, 400", "TOO_LONG, 400", "LIMIT, 429"})
    void 받지_않은_문의는_상태_코드와_함께_고른_종류와_적은_내용을_다시_보인다(InquiryError error, int status) throws Exception {
        InquiryForm form = InquiryForm.of(InquiryKind.OTHER, "적은 <b>글</b>", error);
        given(inquiries.receive(any(), any(), any())).willReturn(Optional.of(form));

        MvcResult result = mvc.perform(post("/contact").param("content", "적은 <b>글</b>"))
                .andExpect(status().is(status))
                .andExpect(view().name("pages/contact"))
                .andExpect(model().attribute("inquiry", form))
                .andExpect(model().attribute("meta", CONTACT_META))
                .andReturn();

        Document page = Jsoup.parse(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(page.select("input[name=kind][checked]").eachAttr("value")).containsExactly("other");
        assertThat(page.select("textarea[name=content]").text()).isEqualTo("적은 <b>글</b>");
    }

    @Test
    void 저장에_실패하면_원인_없는_500이고_로그에는_클래스_이름_사슬만_있다(CapturedOutput output) throws Exception {
        given(inquiries.receive(any(), any(), any()))
                .willThrow(new IllegalStateException(SECRET, new IllegalArgumentException(SECRET)));

        MvcResult result = mvc.perform(post("/contact").param("content", SECRET))
                .andExpect(status().isInternalServerError())
                .andReturn();

        assertThat(result.getResolvedException())
                .isInstanceOf(ResponseStatusException.class)
                .hasNoCause();
        assertThat(result.getResponse().getRedirectedUrl()).isNull();
        assertThat(output.getAll())
                .contains("문의를 저장하지 못함: IllegalStateException ← IllegalArgumentException")
                .doesNotContain(SECRET);
    }
}
