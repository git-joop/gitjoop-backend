package com.gitjoop.mail.render;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

/**
 * 메일 템플릿({@code templates/mail/*.html}, {@code *.txt})을 문자열로 렌더링한다.
 * {@code .html}은 HTML 모드, {@code .txt}는 TEXT 모드 (03-frontend-stack.md §4).
 *
 * <p>웹과 같은 SpEL 식(예: {@code ${digest.top10[0].hook}})을 쓰도록 {@link SpringTemplateEngine}을 쓴다.
 * 웹 화면용 엔진(Boot 자동 설정)과 섞이지 않도록 엔진을 빈으로 노출하지 않고 안에 둔다.
 * 매일 메일·인증 메일 조립은 BE-008이 이 클래스를 써서 만든다.
 */
@Component
public class MailTemplateRenderer {

    private final SpringTemplateEngine engine;

    public MailTemplateRenderer() {
        engine = new SpringTemplateEngine();
        engine.addTemplateResolver(resolver(TemplateMode.HTML, "*.html", 1));
        engine.addTemplateResolver(resolver(TemplateMode.TEXT, "*.txt", 2));
    }

    private static ClassLoaderTemplateResolver resolver(TemplateMode mode, String pattern, int order) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setTemplateMode(mode);
        resolver.setResolvablePatterns(Set.of(pattern));
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCheckExistence(true);
        resolver.setCacheable(true);
        resolver.setOrder(order);
        return resolver;
    }

    /**
     * @param template 확장자를 포함한 템플릿 경로. 예: {@code mail/daily.html}, {@code mail/daily.txt}
     */
    public String render(String template, Map<String, Object> model) {
        return engine.process(template, new Context(Locale.KOREAN, model));
    }
}
