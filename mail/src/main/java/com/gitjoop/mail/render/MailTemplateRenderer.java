package com.gitjoop.mail.render;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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
 * 메일 내용 조립은 {@link MailContentRenderer}가 이 클래스를 써서 한다.
 *
 * <p>템플릿 캐시는 웹과 같은 {@code spring.thymeleaf.cache} 값을 따른다(기본 켜짐, local 프로필은 꺼짐).
 * 그래서 local에서 메일 템플릿을 고치면 재시작 없이 미리 보기에 반영된다.
 */
@Component
public class MailTemplateRenderer {

    private final SpringTemplateEngine engine;

    /** 캐시를 켠 렌더러 (테스트용). */
    public MailTemplateRenderer() {
        this(true);
    }

    @Autowired
    public MailTemplateRenderer(@Value("${spring.thymeleaf.cache:true}") boolean cacheable) {
        engine = new SpringTemplateEngine();
        engine.addTemplateResolver(resolver(TemplateMode.HTML, "*.html", 1, cacheable));
        engine.addTemplateResolver(resolver(TemplateMode.TEXT, "*.txt", 2, cacheable));
    }

    private static ClassLoaderTemplateResolver resolver(TemplateMode mode, String pattern, int order,
                                                        boolean cacheable) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setTemplateMode(mode);
        resolver.setResolvablePatterns(Set.of(pattern));
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCheckExistence(true);
        resolver.setCacheable(cacheable);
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
