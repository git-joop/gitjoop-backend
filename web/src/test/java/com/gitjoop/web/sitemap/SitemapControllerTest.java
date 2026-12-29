package com.gitjoop.web.sitemap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.archive.SitemapQuery;
import com.gitjoop.core.archive.SitemapUrl;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.web.WebSliceTest;
import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** BE-154: GET /sitemap.xml과 GET /robots.txt의 응답 (02-architecture.md §6.2·§6.8). 주소 목록은 core의 SitemapQueryTest가 본다. */
@WebSliceTest
class SitemapControllerTest {

    static final String BASE = TestGitjoopProperties.PUBLIC_BASE_URL_VALUE;
    static final String AMP_BASE = "https://gitjoop.test/a&b";

    @Autowired
    MockMvc mvc;

    @Autowired
    SitemapQuery sitemap;

    /** 사이트맵을 XML로 읽어 {@code 주소 lastmod} 줄로 돌려준다. */
    static List<String> read(byte[] xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultNSInstance();
        Element root = factory.newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml))
                .getDocumentElement();
        assertThat(root.getLocalName()).isEqualTo("urlset");
        assertThat(root.getNamespaceURI()).isEqualTo("http://www.sitemaps.org/schemas/sitemap/0.9");
        List<String> lines = new ArrayList<>();
        NodeList urls = root.getChildNodes();
        for (int i = 0; i < urls.getLength(); i++) {
            Element url = (Element) urls.item(i);
            assertThat(url.getLocalName()).isEqualTo("url");
            StringBuilder line = new StringBuilder();
            for (int j = 0; j < url.getChildNodes().getLength(); j++) {
                Element value = (Element) url.getChildNodes().item(j);
                assertThat(value.getLocalName()).isEqualTo(j == 0 ? "loc" : "lastmod");
                line.append(j == 0 ? "" : " ").append(value.getTextContent());
            }
            lines.add(line.toString());
        }
        return lines;
    }

    @Test
    void 사이트맵이_조회한_주소를_그_순서대로_XML로_준다() throws Exception {
        given(sitemap.urls())
                .willReturn(List.of(
                        new SitemapUrl(BASE + "/", LocalDate.of(2026, 12, 9)),
                        new SitemapUrl(BASE + "/archive/dates", null),
                        new SitemapUrl(BASE + "/repos/acme/kit", LocalDate.of(2026, 12, 8))));

        byte[] body = mvc.perform(get("/sitemap.xml"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/xml;charset=UTF-8"))
                .andExpect(header().string("Cache-Control", "no-cache"))
                .andReturn()
                .getResponse()
                .getContentAsByteArray();

        assertThat(read(body))
                .containsExactly(BASE + "/ 2026-12-09", BASE + "/archive/dates", BASE + "/repos/acme/kit 2026-12-08");
    }

    @Test
    void robots_txt가_설계의_내용과_같고_막는_경로를_적지_않는다() throws Exception {
        mvc.perform(get("/robots.txt"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/plain;charset=UTF-8"))
                .andExpect(content().string("User-agent: *\nAllow: /\n\nSitemap: " + BASE + "/sitemap.xml\n"));
    }

    @Nested
    @TestPropertySource(properties = "gitjoop.public-base-url=" + AMP_BASE)
    class 기준_주소에_앰퍼샌드가_있을_때 {

        @Test
        void 사이트맵이_XML로_읽히고_robots_txt의_주소는_그대로다() throws Exception {
            given(sitemap.urls()).willReturn(List.of(new SitemapUrl(AMP_BASE + "/", null)));

            byte[] body = mvc.perform(get("/sitemap.xml"))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsByteArray();

            assertThat(read(body)).containsExactly(AMP_BASE + "/");
            mvc.perform(get("/robots.txt"))
                    .andExpect(content().string("User-agent: *\nAllow: /\n\nSitemap: " + AMP_BASE + "/sitemap.xml\n"));
        }
    }
}
