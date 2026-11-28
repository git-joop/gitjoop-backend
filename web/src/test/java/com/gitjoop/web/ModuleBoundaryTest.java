package com.gitjoop.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.testsupport.ModuleBoundaryCompiler;
import com.gitjoop.core.testsupport.ModuleBoundaryCompiler.Result;
import org.junit.jupiter.api.Test;

/** 수용 기준: web 모듈 코드에서 batch 클래스를 참조하면 컴파일 오류가 난다 (DEC-18). */
class ModuleBoundaryTest {

    @Test
    void web에서_batch_클래스를_참조하면_컴파일_오류() {
        Result result = ModuleBoundaryCompiler.compile("UsesBatch", """
                package com.gitjoop.web;
                class UsesBatch {
                    com.gitjoop.batch.collect.TrendingClient client;
                }
                """);

        assertThat(result.success()).isFalse();
        assertThat(result.diagnostics()).contains("com.gitjoop.batch.collect");
    }

    @Test
    void web에서_core와_mail은_참조할_수_있다() {
        Result result = ModuleBoundaryCompiler.compile("UsesCoreAndMail", """
                package com.gitjoop.web;
                class UsesCoreAndMail {
                    com.gitjoop.core.view.SiteView site;
                    com.gitjoop.mail.send.MailSender sender;
                }
                """);

        assertThat(result.success()).as(result.diagnostics()).isTrue();
    }
}
