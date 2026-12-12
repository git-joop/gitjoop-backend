package com.gitjoop.mail.support;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import java.util.Map;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** mail 단위 테스트 공용 값. 템플릿은 실제 파일(FE-004)을 쓴다. */
public final class MailTestSupport {

    public static final String BASE_URL = TestGitjoopProperties.PUBLIC_BASE_URL_VALUE;
    public static final String OPERATOR = TestGitjoopProperties.OPERATOR_ADDRESS_VALUE;
    /** 보내는 주소에 표시 이름을 붙인 값. 표시 이름이 그대로 실리는지 보려고 필수 값과 다르게 둔다. */
    public static final String FROM = "깃줍 <" + TestGitjoopProperties.FROM_ADDRESS_VALUE + ">";

    private MailTestSupport() {}

    public static GitjoopProperties properties() {
        Map<String, String> values = TestGitjoopProperties.asMap(TestGitjoopProperties.required());
        values.put("gitjoop.mail.from-address", FROM);
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("gitjoop", GitjoopProperties.class)
                .get();
    }

    public static SiteView site() {
        GitjoopProperties p = properties();
        return new SiteView(
                p.site().name(), p.publicBaseUrl(), p.site().contact(), p.site().mailProcessor());
    }

    public static ThemeView theme() {
        return new ThemeView(Map.of("accent", "#2f6fed"), Map.of(), "sans", "sans", "mono", "sans", "mono", "깃줍");
    }

    public static MailContentRenderer contents() {
        return new MailContentRenderer(new MailTemplateRenderer(), site(), theme());
    }
}
