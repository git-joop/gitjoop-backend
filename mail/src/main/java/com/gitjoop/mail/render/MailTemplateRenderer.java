package com.gitjoop.mail.render;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

@Component
public class MailTemplateRenderer {

    private final SpringTemplateEngine engine;

    public MailTemplateRenderer() {
        this(true);
    }

    @Autowired
    public MailTemplateRenderer(@Value("${spring.thymeleaf.cache:true}") boolean cacheable) {
        engine = new SpringTemplateEngine();
        engine.addTemplateResolver(resolver(TemplateMode.HTML, "*.html", 1, cacheable));
        engine.addTemplateResolver(resolver(TemplateMode.TEXT, "*.txt", 2, cacheable));
    }

    private static ClassLoaderTemplateResolver resolver(
            TemplateMode mode, String pattern, int order, boolean cacheable) {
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

    public String render(String template, Map<String, Object> model) {
        String rendered = engine.process(template, new Context(Locale.KOREAN, model));
        return template.endsWith(".txt") ? HtmlUtils.htmlUnescape(rendered) : rendered;
    }
}
