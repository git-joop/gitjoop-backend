package com.gitjoop.web.fragments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.web.WebSliceTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * BE-073 수용 기준(03-frontend-stack.md §3): 공통 head의 :root 변수는 theme.yml의 colors.light 순서로, 어두운 화면
 * {@code @media} 안의 변수는 colors.dark 순서로 나온다. 기대 순서는 ThemeLoader를 거치지 않고 theme.yml 글을 줄 단위로 읽어 얻는다.
 */
@WebSliceTest
class ThemeVariableOrderTest {

    static final Pattern LIGHT_ROOT = Pattern.compile("(?s)<style>.*?\\n\\s*:root\\s*\\{(.*?)}");
    static final Pattern DARK_ROOT =
            Pattern.compile("(?s)@media \\(prefers-color-scheme: dark\\)\\s*\\{\\s*:root\\s*\\{(.*?)}");
    static final Pattern VARIABLE = Pattern.compile("--([a-z-]+):");

    @Autowired
    MockMvc mvc;

    /** theme.yml의 colors 아래 {@code section}(light·dark)에 적힌 키를 적힌 순서대로. */
    static List<String> fileOrder(String section) throws IOException {
        String yml = new ClassPathResource("theme/theme.yml").getContentAsString(StandardCharsets.UTF_8);
        Matcher block =
                Pattern.compile("(?m)^  " + section + ":\\n((?:^    .*\\n)+)").matcher(yml);
        assertThat(block.find()).as("colors.%s", section).isTrue();
        List<String> keys = Pattern.compile("(?m)^    ([a-z-]+):")
                .matcher(block.group(1))
                .results()
                .map(r -> r.group(1))
                .toList();
        assertThat(keys).hasSizeGreaterThanOrEqualTo(10);
        return keys;
    }

    static List<String> variables(String html, Pattern block) {
        Matcher m = block.matcher(html);
        assertThat(m.find()).as(block.pattern()).isTrue();
        return VARIABLE.matcher(m.group(1)).results().map(r -> r.group(1)).toList();
    }

    String head() throws Exception {
        return mvc.perform(get(FragmentProbeController.PATH))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    @Test
    void root_변수는_colors_light_순서로_나오고_글꼴_변수가_뒤따른다() throws Exception {
        List<String> light = fileOrder("light");
        List<String> rendered = variables(head(), LIGHT_ROOT);

        assertThat(rendered.subList(0, light.size())).containsExactlyElementsOf(light);
        assertThat(rendered.subList(light.size(), rendered.size()))
                .containsExactly("font-display", "font-web", "font-mono");
    }

    @Test
    void 어두운_화면_변수는_colors_dark_순서로_나온다() throws Exception {
        assertThat(variables(head(), DARK_ROOT)).containsExactlyElementsOf(fileOrder("dark"));
    }
}
