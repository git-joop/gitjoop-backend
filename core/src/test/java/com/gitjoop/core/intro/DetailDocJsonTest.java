package com.gitjoop.core.intro;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-043 자세한 분석 저장 형식 detail_doc (02-architecture.md §6.6 ④). */
class DetailDocJsonTest {

    static final DetailDoc DOC = new DetailDoc(List.of(
            new DetailDoc.Section("어떤 프로젝트인가요", List.of("**Strata**는 \"도구\"예요", "<b>x</b>"), null),
            new DetailDoc.Section(
                    "어떻게 쓰나요",
                    List.of("`pip install strata`"),
                    List.of(
                            new DetailDoc.FlowStep("설치", "`pip install strata`로 설치해요"),
                            new DetailDoc.FlowStep("실행", "실행해요"))),
            new DetailDoc.Section("알아 둘 점", List.of(), List.of(new DetailDoc.FlowStep("a", "b")))));

    @Test
    void 쓴_것을_읽으면_같다() {
        assertThat(DetailDocJson.read(DetailDocJson.write(DOC))).contains(DOC);
    }

    @Test
    void 버전_1과_소제목_목록으로_쓰고_흐름이_없으면_null이다() {
        DetailDoc doc = new DetailDoc(List.of(
                new DetailDoc.Section("어떤 프로젝트인가요", List.of("가"), null),
                new DetailDoc.Section("어떻게 쓰나요", List.of(), List.of(new DetailDoc.FlowStep("설치", "한다")))));

        assertThat(DetailDocJson.write(doc))
                .isEqualTo(
                        "{\"version\":1,\"sections\":["
                                + "{\"title\":\"어떤 프로젝트인가요\",\"paragraphs\":[\"가\"],\"flow\":null},"
                                + "{\"title\":\"어떻게 쓰나요\",\"paragraphs\":[],\"flow\":[{\"name\":\"설치\",\"description\":\"한다\"}]}]}");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                " ",
                "{",
                "[]",
                "\"문자열\"",
                "{\"version\":2,\"sections\":[]}",
                "{\"version\":\"1\",\"sections\":[]}",
                "{\"sections\":[]}",
                "{\"version\":1}",
                "{\"version\":1,\"sections\":{}}",
                "{\"version\":1,\"sections\":[{\"paragraphs\":[],\"flow\":null}]}",
                "{\"version\":1,\"sections\":[{\"title\":\"t\",\"paragraphs\":[1],\"flow\":null}]}",
                "{\"version\":1,\"sections\":[{\"title\":\"t\",\"paragraphs\":[],\"flow\":\"x\"}]}",
                "{\"version\":1,\"sections\":[{\"title\":\"t\",\"paragraphs\":[],\"flow\":[{\"name\":\"n\"}]}]}"
            })
    void 읽을_수_없으면_빈_값이다(String json) {
        assertThat(DetailDocJson.read(json)).isEmpty();
    }

    @Test
    void 소제목이_없는_버전_1은_빈_문서다() {
        assertThat(DetailDocJson.read("{\"version\":1,\"sections\":[]}")).contains(new DetailDoc(List.of()));
    }
}
