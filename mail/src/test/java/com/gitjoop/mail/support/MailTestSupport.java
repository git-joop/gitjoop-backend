package com.gitjoop.mail.support;

import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.view.SiteView;
import com.gitjoop.core.view.ThemeView;
import com.gitjoop.mail.render.MailContentRenderer;
import com.gitjoop.mail.render.MailTemplateRenderer;
import java.util.Map;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** mail 단위 테스트 공용 값. 템플릿은 실제 파일(자리 표시 상태 포함)을 쓴다. */
public final class MailTestSupport {

    public static final String BASE_URL = "https://gitjoop.test";
    public static final String OPERATOR = "operator@gitjoop.test";
    public static final String FROM = "깃줍 <hello@gitjoop.test>";

    private MailTestSupport() {}

    public static GitjoopProperties properties() {
        Map<String, String> values = Map.of(
                "gitjoop.public-base-url", BASE_URL,
                "gitjoop.mail.operator-address", OPERATOR,
                "gitjoop.mail.from-address", FROM);
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("gitjoop", GitjoopProperties.class).get();
    }

    public static SiteView site() {
        GitjoopProperties p = properties();
        return new SiteView(p.site().name(), p.publicBaseUrl(), p.site().contact(), p.site().mailProcessor());
    }

    public static ThemeView theme() {
        return new ThemeView(Map.of("accent", "#2f6fed"), Map.of(), "sans", "sans", "깃줍");
    }

    public static MailContentRenderer contents() {
        return new MailContentRenderer(new MailTemplateRenderer(), site(), theme());
    }
}
