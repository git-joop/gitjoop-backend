package com.gitjoop.core.theme;

import com.gitjoop.core.view.ThemeView;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * {@code theme.yml}을 읽어 {@link ThemeView}로 만든다 (DEC-19, 03-frontend-stack.md §3).
 *
 * <pre>
 * colors:
 *   light: { bg: "#fff", accent: "#...", ... }   # 04-ui-design.md §6 토큰 이름
 *   dark:  { ... }
 * font:
 *   web: "..."
 *   mail: "..."
 * logo:
 *   text: "깃줍"
 * </pre>
 */
public final class ThemeLoader {

    private ThemeLoader() {}

    public static ThemeView load(Resource resource) {
        if (!resource.exists()) {
            throw new IllegalStateException("테마 파일이 없습니다: " + resource.getDescription());
        }
        try (InputStream in = resource.getInputStream()) {
            Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(in);
            Map<?, ?> root = asMap(loaded, "(루트)");
            Map<?, ?> colors = asMap(root.get("colors"), "colors");
            Map<?, ?> font = asMap(root.get("font"), "font");
            Map<?, ?> logo = asMap(root.get("logo"), "logo");
            return new ThemeView(
                    stringMap(colors.get("light"), "colors.light"),
                    stringMap(colors.get("dark"), "colors.dark"),
                    requiredString(font.get("web"), "font.web"),
                    requiredString(font.get("mail"), "font.mail"),
                    requiredString(logo.get("text"), "logo.text"));
        } catch (IOException e) {
            throw new IllegalStateException("테마 파일을 읽지 못했습니다: " + resource.getDescription(), e);
        }
    }

    private static Map<?, ?> asMap(Object value, String key) {
        if (value instanceof Map<?, ?> map) {
            return map;
        }
        throw new IllegalStateException("theme.yml의 '" + key + "' 항목이 없거나 형식이 맞지 않습니다");
    }

    private static Map<String, String> stringMap(Object value, String key) {
        Map<String, String> result = new LinkedHashMap<>();
        asMap(value, key).forEach((k, v) -> result.put(String.valueOf(k), requiredString(v, key + "." + k)));
        return Map.copyOf(result);
    }

    private static String requiredString(Object value, String key) {
        if (value == null) {
            throw new IllegalStateException("theme.yml의 '" + key + "' 값이 없습니다");
        }
        return String.valueOf(value);
    }
}
