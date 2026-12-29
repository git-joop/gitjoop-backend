package com.gitjoop.batch.detail;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.batch.detail.ReadmeTailSelector.Part;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BE-130, BE-132: 02-architecture.md §2.5 "긴 README의 뒤쪽" ②·③의 표와 규칙을 확인한다. */
@Execution(ExecutionMode.CONCURRENT)
class ReadmeTailSelectorTest {

    private static final int HEAD = 20_000;

    /** 앞부분을 {@code front}로 시작해 정확히 HEAD자로 채우고 바로 뒤에 {@code tail}을 잇는다. */
    static String longReadme(String front, String tail) {
        return front + "가".repeat(HEAD - front.length() - 1) + "\n" + tail;
    }

    private static final Map<String, String> HEADING_OF_TOPIC = new TreeMap<>(Map.of(
            "LICENSE", "License",
            "COST", "Pricing",
            "DATA", "Privacy",
            "SECURITY", "Security",
            "ENV", "Requirements",
            "LIMIT", "Limitations"));

    static List<Part> tail(String tail) {
        return ReadmeTailSelector.select(longReadme("# Tool\n", tail), HEAD);
    }

    static List<String> headings(String tail) {
        return tail(tail).stream().map(Part::heading).toList();
    }

    static List<String> bodies(String tail) {
        return tail(tail).stream().map(Part::body).toList();
    }

    static int chars(List<Part> parts) {
        return parts.stream().mapToInt(part -> part.body().length()).sum();
    }

    // ── 고를 것이 없을 때 ─────────────────────────────────────

    @Test
    void 한도와_같거나_짧으면_빈_목록이고_한_글자라도_넘으면_뒤쪽을_본다() {
        String readme = "## License\nMIT";

        assertThat(ReadmeTailSelector.select(readme, readme.length() + 1)).isEmpty();
        assertThat(ReadmeTailSelector.select(readme, readme.length())).isEmpty();
        assertThat(ReadmeTailSelector.select(readme, readme.length() - 1))
                .containsExactly(new Part("License", "T", 1, true));
    }

    @Test
    void 뒤쪽에_맞는_곳이_없거나_본문이_비었으면_빈_목록이다() {
        assertThat(tail("## Usage\n글\n\n## Install\n글\n")).isEmpty();
        assertThat(tail("## License\n\n## Usage\n글\n")).isEmpty();
    }

    // ── 소제목 ──────────────────────────────────────────────

    @Test
    void future_agi_모양이면_유료_라이선스와_이메일_주소_전송이_모두_있다() {
        String license = "The core is Apache 2.0. Code in directories named `ee/` is under the Enterprise License.";
        String telemetry = "Self-hosted installs send **email addresses** by default.";

        assertThat(tail("## Open source and your data\n\n" + license + "\n\n## Roadmap\n글\n\n## Telemetry\n\n"
                        + telemetry + "\n"))
                .containsExactly(
                        new Part("Open source and your data", license, license.length(), true),
                        new Part("Telemetry", telemetry, telemetry.length(), true));
    }

    @Test
    void 앞부분에만_있는_소제목은_고르지_않는다() {
        assertThat(ReadmeTailSelector.select(longReadme("## License\nMIT\n## Usage\n", "## Install\n글\n"), HEAD))
                .isEmpty();
    }

    @Test
    void 맞는_소제목의_가운데서_잘리면_남은_뒤쪽만_그_이름으로_고른다() {
        assertThat(ReadmeTailSelector.select(longReadme("## License\n", "남은 글\n\n## Usage\n글\n"), HEAD))
                .containsExactly(new Part("License", "남은 글", 4, true));
    }

    @Test
    void 위_단계_소제목의_주제는_앞부분에_있어도_물려받고_1단계는_물려주지_않는다() {
        assertThat(headings("## Privacy\n글\n### What we send\n글\n#### Fields\n글\n## Usage\n글\n"))
                .containsExactly("Privacy", "What we send", "Fields");
        assertThat(ReadmeTailSelector.select(longReadme("## Privacy\n", "### What we send\n글\n"), HEAD))
                .containsExactly(new Part("What we send", "글", 1, true));
        assertThat(headings("# Privacy Tool\n글\n## Usage\n글\n")).containsExactly("Privacy Tool");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Contributing",
                "How to contribute",
                "Contributors",
                "Developing",
                "Development",
                "Developers",
                "Sponsors",
                "Supported by",
                "Backers",
                "Supporters",
                "Acknowledgments",
                "Acknowledgement",
                "Credits",
                "Star History",
                "Changelog",
                "Release notes",
                "What's new",
                "What’s new",
                "New in 2.0",
                "Roadmap",
                "Citation",
                "Cite",
                "贡献",
                "贊助",
                "赞助",
                "致谢",
                "更新日志",
                "스폰서",
                "기여하기",
                "貢献",
                "謝辞",
                "スポンサー"
            })
    void 빼는_소제목과_그_아래에서는_라이선스_소제목만_고른다(String skipped) {
        assertThat(headings("## " + skipped
                        + "\ntelemetry\n### Security\n글\n### 그 밖\n| telemetry |\n### License\nMIT\n## Usage\n글\n"))
                .containsExactly("License");
    }

    @Test
    void 문서_제목이_빼는_소제목이면_자기_본문만_빠지고_아래는_고른다() {
        assertThat(ReadmeTailSelector.select(
                        longReadme("# Developer Toolkit\n", "telemetry\n\n## Telemetry\n글\n## Pricing\n값\n"), HEAD))
                .containsExactly(new Part("Telemetry", "글", 1, true), new Part("Pricing", "값", 1, true));
    }

    @Test
    void 빼는_소제목의_낱말이_주제_낱말과_함께_있으면_라이선스만_먼저다() {
        assertThat(headings("## License and credits\n글\n## Security credits\n글\n## Roadmap and pricing\n글\n"))
                .containsExactly("License and credits");
    }

    @Test
    void 여덟_낱말부터는_문장으로_보아_주제가_없지만_빼는_소제목은_된다() {
        assertThat(headings("## one two three four five six pricing\n글\n")).hasSize(1);
        assertThat(headings("## one two three four five six seven pricing\n글\n"))
                .isEmpty();
        assertThat(headings("## one two — & three four five six pricing\n글\n")).hasSize(1);
        assertThat(headings("## New in v1.0: Antigravity CLI, as an image route and agent\ntelemetry\n"))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Web Application Security Testing",
                "Security Tools",
                "Security skills",
                "Cloud security",
                "Password safety",
                "API security",
                "AI security",
                "Tool permissions"
            })
    void 보안_도구의_기능_목록은_고르지_않는다(String heading) {
        assertThat(tail("## " + heading + "\n글\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "License",
                "LICENCE",
                "Licensing",
                "Licensed",
                "Enterprise",
                "Enterprise Edition",
                "Commercial use",
                "许可证",
                "开源协议",
                "授权",
                "授權",
                "許可",
                "ライセンス",
                "라이선스",
                "라이센스",
                "Pricing",
                "Price",
                "Prices",
                "Billing",
                "Cost",
                "Costs",
                "Paid",
                "Subscription",
                "Subscriptions",
                "Quota",
                "Quotas",
                "Usage limit",
                "Usage limits",
                "Rate limit",
                "Rate limits",
                "Spend",
                "Spending",
                "Free tier",
                "Plans",
                "价格",
                "價格",
                "定价",
                "收费",
                "费用",
                "費用",
                "料金",
                "요금",
                "비용",
                "가격",
                "Privacy",
                "Telemetry",
                "GDPR",
                "Your data",
                "User data",
                "Usage data",
                "Personal data",
                "Data collection",
                "Data usage",
                "Data handling",
                "Data retention",
                "Data sharing",
                "Data privacy",
                "Data processing",
                "Usage statistics",
                "隐私",
                "隱私",
                "遥测",
                "数据收集",
                "プライバシー",
                "テレメトリ",
                "개인정보 처리",
                "텔레메트리",
                "데이터 수집",
                "Security",
                "Permission",
                "Permissions",
                "Sandbox",
                "Sandboxing",
                "Safety",
                "Trust model",
                "Trust boundary",
                "Threat model",
                "API key",
                "API keys",
                "Authentication",
                "安全",
                "权限",
                "權限",
                "セキュリティ",
                "権限",
                "보안",
                "권한",
                "Requirement",
                "Requirements",
                "Prerequisite",
                "Prerequisites",
                "Hardware",
                "Supported platforms",
                "Supported systems",
                "Supported devices",
                "Supported OS",
                "环境要求",
                "系统要求",
                "前置",
                "依赖",
                "必要",
                "動作環境",
                "요구 사항",
                "필요한 환경",
                "사전 준비",
                "Limitation",
                "Limitations",
                "Limits",
                "Caveat",
                "Caveats",
                "Known issue",
                "Known issues",
                "Disclaimer",
                "Disclaimers",
                "Legal",
                "Ethical",
                "Responsible use",
                "Warning",
                "Warnings",
                "Not supported",
                "Important note",
                "Important notes",
                "限制",
                "免责",
                "免責",
                "局限",
                "已知问题",
                "制限",
                "注意事項",
                "제한",
                "한계",
                "주의"
            })
    void 표의_소제목_낱말을_모두_고른다(String heading) {
        assertThat(tail("## 🔐 **" + heading + "**\n글\n"))
                .singleElement()
                .satisfies(part -> assertThat(part.body()).isEqualTo("글"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Costly", "Unlimited", "Delimits", "Legally", "Planset", "Insecurity", "Data"})
    void 영어는_낱말_단위로_본다(String heading) {
        assertThat(tail("## " + heading + "\n글\n")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "Licenses,LICENSE",
        "Licences,LICENSE",
        "Licence,LICENSE",
        "Licencing,LICENSE",
        "Licenced,LICENSE",
        "Third-party licenses,LICENSE",
        "Trust boundaries,SECURITY",
        "Trust models,SECURITY",
        "Threat models,SECURITY",
        "Pre-requisites,ENV",
        "Pre requisites,ENV",
        "Supported operating systems,ENV"
    })
    void 소제목의_복수와_영국식_표기도_그_주제로_고른다(String heading, String topic) {
        assertThat(headings("## " + heading + "\n글\n")).containsExactly(heading);

        String body = "\n" + "가".repeat(1_000) + "\n";
        String everyTopic = HEADING_OF_TOPIC.values().stream()
                .map(each -> "## " + each + body)
                .collect(Collectors.joining());
        List<String> picked = headings("## " + heading + body + everyTopic);
        assertThat(picked).as("주제마다 한 곳씩 6,000자가 차므로 같은 주제의 둘째 곳만 빠진다").hasSize(6);
        assertThat(HEADING_OF_TOPIC.values().stream().filter(each -> !picked.contains(each)))
                .containsExactly(HEADING_OF_TOPIC.get(topic));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Rate limiting", "Rate-limiting", "Limit", "Unlimited", "Costly", "Free tiers"})
    void 일부러_넣지_않은_소제목은_주제가_없다(String heading) {
        assertThat(tail("## " + heading + "\n글\n")).isEmpty();
        assertThat(headings("## " + heading + "\n글\n### 아래\n글\n")).isEmpty();
    }

    @Test
    void 소제목_이름의_문자_참조를_바꾼_이름으로_비교하고_돌려준다() {
        assertThat(headings("## Your&nbsp;data &amp; you\n글\n")).containsExactly("Your data & you");
        assertThat(tail("## What&#39;s new\ntelemetry\n")).isEmpty();
    }

    @Test
    void details가_닫힌_뒤에_이어지는_글은_앞부분과_한_곳이고_한도도_한_번만_센다() {
        String before = "가".repeat(1_500);
        String after = "나".repeat(1_500);

        List<Part> parts = tail("## License\n" + before + "\n<details><summary>Full text</summary>\n안\n</details>\n"
                + after + "\n## Usage\n글\n");

        assertThat(parts).extracting(Part::heading).containsExactly("License", "Full text");
        assertThat(parts.getFirst().fullLength()).isEqualTo((before + "\n<details>\n\n" + after).length());
        assertThat(parts.getFirst().body()).hasSize(2_000).startsWith(before).endsWith("나");
        assertThat(parts.getLast().body()).isEqualTo("안\n</details>");
    }

    @Test
    void 자르는_자리가_details_안이면_그_뒤에_이어지는_글도_앞_소제목의_이름으로_고른다() {
        assertThat(ReadmeTailSelector.select(
                        longReadme("## License\n글\n<details><summary>더</summary>\n", "안\n</details>\n밖\n"), HEAD))
                .containsExactly(new Part("더", "안\n</details>", 12, true), new Part("License", "밖", 1, true));
    }

    @Test
    void 소제목_글은_100자까지다() {
        assertThat(headings("## License " + "가".repeat(200) + "\n글\n")).containsExactly("License " + "가".repeat(92));
    }

    // ── 언급 ────────────────────────────────────────────────

    @Test
    void 소제목_밖의_문단에_낱말이_있으면_그_문단만_고른다() {
        assertThat(tail("## Usage\n앞 문단\n\nIt sends telemetry\nevery day.\n\n뒤 문단\n"))
                .containsExactly(new Part("Usage", "It sends telemetry\nevery day.", 29, true));
        assertThat(ReadmeTailSelector.select(longReadme("", "telemetry\n"), HEAD))
                .containsExactly(new Part("", "telemetry", 9, true));
    }

    @Test
    void 문단이_600자를_넘으면_낱말이_든_줄만_고른다() {
        String row = "| " + "가".repeat(100) + " |\n";
        String table = row.repeat(3) + "| telemetry 하나 |\n" + row.repeat(3) + "| telemetry 둘, telemetry 셋 |\n";

        assertThat(bodies("## Usage\n" + table)).containsExactly("| telemetry 하나 |", "| telemetry 둘, telemetry 셋 |");
        assertThat(bodies("## Usage\n" + "가".repeat(590) + "\ntelemetry"))
                .containsExactly("가".repeat(590) + "\ntelemetry");
        assertThat(bodies("## Usage\n" + "가".repeat(591) + "\ntelemetry")).containsExactly("telemetry");
        assertThat(bodies("## Usage\n" + "가".repeat(600) + "\n- usage\ndata\n글\n"))
                .containsExactly("- usage\ndata");
    }

    @Test
    void 긴_문단은_줄마다_주제를_따로_정한다() {
        String row = "| " + "가".repeat(300) + " |\n";
        String cost = "| billed " + "나".repeat(591) + " |\n";
        String data = "| telemetry " + "다".repeat(588) + " |\n";

        List<String> bodies = bodies("## Usage\n" + row + row + cost.repeat(3) + data);

        assertThat(bodies).hasSize(3);
        assertThat(bodies.subList(0, 2)).allMatch(body -> body.startsWith("| billed"));
        assertThat(bodies.getLast()).startsWith("| telemetry");
    }

    @Test
    void 줄바꿈에_걸친_낱말은_걸친_줄이_한_곳이고_넣은_줄은_다시_넣지_않는다() {
        String filler = "가".repeat(600) + "\n";

        assertThat(bodies("## Usage\n" + filler + "a usage\ndata b usage\ndata c\ntelemetry d\n"))
                .containsExactly("a usage\ndata b usage\ndata c", "telemetry d");
        assertThat(bodies("## Usage\n" + filler + "a free\ntier, telemetry\n글\n"))
                .containsExactly("a free\ntier, telemetry");
    }

    // ── 긴 줄 자르기 ──────────────────────────────────────────

    static Part only(String line) {
        List<Part> parts = tail("## Usage\n" + line + "\n");
        assertThat(parts).hasSize(1);
        assertThat(parts.getFirst().fullLength()).isEqualTo(line.strip().length());
        return parts.getFirst();
    }

    @Test
    void 낱말이_앞_200자_안에서_시작하면_앞_600자다() {
        String line = "가".repeat(199) + " telemetry " + "나".repeat(900);

        assertThat(only("  " + line)).isEqualTo(new Part("Usage", line.substring(0, 600), line.length(), true));
        assertThat(only("가" + line).fromStart()).isFalse();
    }

    @Test
    void 낱말이_뒤에_있으면_처음_나온_낱말의_200자_앞부터_600자다() {
        String line = "가".repeat(899) + " telemetry " + "나".repeat(900) + " telemetry " + "다".repeat(900);

        assertThat(only(line)).isEqualTo(new Part("Usage", line.substring(700, 1_300), line.length(), false));
    }

    @Test
    void 낱말이_줄_끝에_있으면_줄의_마지막_600자다() {
        String line = "가".repeat(990) + " telemetry";

        assertThat(only(line)).isEqualTo(new Part("Usage", line.substring(400), 1_000, false));
        String words = "abcdefg ".repeat(120) + "telemetry";
        assertThat(only(words).body())
                .startsWith("abcdefg ")
                .endsWith("telemetry")
                .hasSizeLessThanOrEqualTo(600);
    }

    @ParameterizedTest
    @CsvSource({"0,700", "1,702", "39,740", "40,700"})
    void 시작은_40자_안의_첫_공백_다음으로_옮긴다(int space, int start) {
        StringBuilder line = new StringBuilder("a".repeat(899) + " telemetry " + "b".repeat(900));
        line.setCharAt(space == 0 ? 699 : 700 + space, ' ');

        assertThat(only(line.toString()))
                .isEqualTo(new Part("Usage", line.substring(start, start + 600), line.length(), false));
    }

    @Test
    void 공백이_없는_중국어_줄에서는_시작을_옮기지_않는다() {
        String line = "数".repeat(900) + "telemetry" + "据".repeat(900);

        assertThat(only(line).body()).isEqualTo(line.substring(700, 1_300));
    }

    @ParameterizedTest
    @ValueSource(strings = {"😀", "👨‍👩‍👧‍👦", "👍🏽", "🇰🇷", "❤️"})
    void 둘레의_앞도_뒤도_이모지의_한가운데서_자르지_않는다(String emoji) {
        for (int shift = 0; shift < emoji.length(); shift++) {
            String line =
                    "数".repeat(shift) + emoji.repeat(1_000) + "telemetry" + "数".repeat(shift) + emoji.repeat(1_000);
            String body = only(line).body();
            String[] sides = body.split("telemetry", -1);

            assertThat(sides).hasSize(2);
            assertThat(sides[0].replace(emoji, "")).isEmpty();
            assertThat(sides[0].length()).isBetween(201 - emoji.length(), 200);
            assertThat(sides[1].replace(emoji, "")).isEqualTo("数".repeat(shift));
            assertThat(body.length()).isBetween(601 - emoji.length(), 600);
        }
    }

    @Test
    void 남은_자리가_600자보다_적으면_그_길이로_낱말_둘레를_넣는다() {
        String line = "가".repeat(899) + " telemetry " + "나".repeat(900);
        String first = "## Usage\n" + ("telemetry " + "다".repeat(490) + "\n\n").repeat(3);

        Part last = tail(first + line + "\n").getLast();

        assertThat(last).isEqualTo(new Part("Usage", line.substring(800, 1_100), line.length(), false));
        String license = ("## License\n" + "라".repeat(1_900) + "\n").repeat(3);
        assertThat(tail(license + "## Usage\n" + line + "\n").getLast())
                .isEqualTo(new Part("Usage", line.substring(800, 1_100), line.length(), false));
        String paragraph = "마".repeat(400) + " telemetry";
        assertThat(tail(license + "## Usage\n" + paragraph + "\n").getLast())
                .isEqualTo(new Part("Usage", paragraph.substring(110), 410, false));
    }

    @Test
    void 언급은_한_곳_600자_모두_1800자를_넘지_않는다() {
        List<Part> parts = tail("## Usage\n" + ("telemetry " + "가".repeat(690) + "\n\n").repeat(5));

        assertThat(parts).hasSize(3).allSatisfy(part -> {
            assertThat(part.body()).hasSize(600);
            assertThat(part.fullLength()).isEqualTo(700);
        });
        assertThat(chars(tail("## Usage\n" + ("telemetry " + "가".repeat(490) + "\n\n").repeat(5))))
                .isEqualTo(1_800);
    }

    @Test
    void 주제가_있는_소제목과_소제목_줄은_언급으로_또_고르지_않는다() {
        assertThat(tail("## Security\ntelemetry\n\nlicense key\n")).hasSize(1);
        assertThat(tail("## Web security and telemetry of all eight whole words\n글\n"))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "commercial license",
                "enterprise license key",
                "paid license",
                "proprietary license",
                "separate license",
                "license key",
                "non-commercial",
                "commercially licensed",
                "commercial use",
                "not covered under",
                "not licensed under",
                "enterprise plan",
                "paid plans",
                "pro tier",
                "team tiers",
                "paid version",
                "paid features",
                "paid account",
                "paid subscriptions",
                "subscription",
                "subscription quota",
                "free tier",
                "per month",
                "cost money",
                "costs money",
                "usage-based",
                "billed",
                "credit card",
                "telemetry",
                "usage data",
                "usage statistics",
                "opt out",
                "personal data",
                "email address",
                "email addresses",
                "data collection",
                "leaves your machine",
                "leave your device",
                "leaves your computer",
                "leave your network",
                "never leave",
                "never leaves",
                "third-party server",
                "third-party servers",
                "root access",
                "full access",
                "sandbox disabled",
                "without sandbox",
                "without a sandbox",
                "arbitrary code",
                "arbitrary commands",
                "run as root",
                "runs as root",
                "need an API key",
                "requires API key",
                "your own API key",
                "API key required",
                "API key is required",
                "linux-only",
                "macOS-only",
                "Windows-only",
                "only works on",
                "only runs on",
                "only available on",
                "requires NVIDIA",
                "require GPU",
                "requires cuda",
                "requires Docker",
                "requires python",
                "requires node",
                "requires macos",
                "requires windows",
                "requires linux",
                "requires an android",
                "requires ios",
                "not supported",
                "not yet supported",
                "not production-ready",
                "not recommended for production",
                "no supported way",
                "does not support",
                "known limitation",
                "known limitations",
                "is experimental",
                "are experimental",
                "remains experimental",
                "still experimental",
                "experimental feature",
                "experimental supports"
            })
    void 표의_언급_낱말을_모두_찾는다(String mention) {
        assertThat(bodies("## Usage\n글 " + mention + ".\n")).containsExactly("글 " + mention + ".");
        assertThat(bodies("## Usage\n글 x" + mention + "x.\n")).isEmpty();
    }

    @Test
    void 언급의_낱말_사이에_줄바꿈이나_꾸밈_기호가_있어도_찾는다() {
        assertThat(tail("## Usage\nIt **never** leaves\n\nsends usage\ndata\n")).hasSize(2);
    }

    // ── 관사, 줄임말, 복수, 영국식 ────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "requires a GPU",
                "requires a Docker",
                "requires the Linux",
                "is an experimental",
                "without a sandbox",
                "needs an API key",
                "requires **a** GPU",
                "requires a\nGPU",
                "isn't supported",
                "aren't supported",
                "isn’t supported",
                "aren’t supported",
                "isn't yet supported",
                "isn't production-ready",
                "isn't recommended for production",
                "aren't covered under",
                "isn't licensed under",
                "doesn't support",
                "doesn’t support",
                "it's experimental",
                "it’s experimental",
                "they're experimental",
                "they’re experimental",
                "is currently experimental",
                "are currently experimental",
                "it's currently experimental",
                "they're currently experimental",
                "commercial licenses",
                "enterprise licenses keys",
                "license keys",
                "free tiers",
                "credit cards",
                "opt-outs",
                "opt outs",
                "API keys required",
                "API keys are required",
                "API keys is required",
                "needs API keys",
                "requires API keys",
                "your own API keys",
                "commercial licence",
                "commercial licences",
                "licence key",
                "licence keys",
                "commercially licenced",
                "not licenced under",
                "noncommercial",
                "needs Docker",
                "need Node",
                "Needs Node.js 20.19+",
                "paid subscriptions"
            })
    void 관사_줄임말_복수_영국식_표기도_언급이다(String mention) {
        assertThat(bodies("## Usage\n앞 문단\n\n글 " + mention + ".\n\n뒤 문단\n")).containsExactly("글 " + mention + ".");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "unsupported",
                "do not support",
                "don't support",
                "don’t support",
                "subscriptions",
                "WMI subscriptions",
                "opted out",
                "e-mail address",
                "optout",
                "opt - out",
                "OpenAI's experimental",
                "OpenAI’s experimental",
                "requires a the GPU",
                "requires another GPU",
                "requires aGPU",
                "wasn't supported",
                "isnt supported"
            })
    void 일부러_넣지_않은_표기는_언급이_아니다(String text) {
        assertThat(tail("## Usage\n글 " + text + ".\n")).isEmpty();
    }

    // ── 링크, 주소, 태그, &nbsp; ─────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "commercial [license](x)",
                "[commercial](https://a.b/c) license",
                "commercial&nbsp;license",
                "commercial <b>license</b>",
                "[commercial](https://a.b/c_(d)) license",
                "[commercial](x \"제목\") [license][l]",
                "commercial https://a.b/c license",
                "commercial <https://a.b/c> license",
                "commercial<br/>license",
                "commercial <a\nhref=\"x\">license</a>",
                "[commercial\nlicense](x)",
                "requires&nbsp;a&nbsp;[GPU](x)",
                "[![그림](a.png) commercial](x) license",
                "**[commercial](x)** license"
            })
    void 링크와_태그가_끼어도_언급이고_본문은_원문_그대로다(String mention) {
        String paragraph = "글 " + mention + "&nbsp;끝 [문서](https://a.b/c).";

        assertThat(tail("## Usage\n앞 문단\n\n" + paragraph + "\n\n뒤 문단\n"))
                .containsExactly(new Part("Usage", paragraph, paragraph.length(), true));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[문서](https://x.y/telemetry)",
                "[문서](docs/telemetry.md)",
                "[문서](a_(b)/telemetry)",
                "[문서][telemetry]",
                "[![그림](telemetry.png)](docs/telemetry.md)",
                "[글 [0] 글](docs/telemetry.md)",
                "https://x.y/telemetry",
                "HTTP://x.y/a_(telemetry)",
                "<https://x.y/telemetry>",
                "<img alt=\"telemetry\"\nsrc=\"telemetry.png\">",
                "commercial [license]",
                "opt<out"
            })
    void 주소와_태그에만_있는_낱말은_언급이_아니다(String text) {
        assertThat(tail("## Usage\n글 " + text + " 글\n")).isEmpty();
    }

    @Test
    void 자르는_자리가_주소의_가운데여도_남은_주소는_언급이_아니다() {
        String readme = "가".repeat(100) + " [문서](https://x.y/telemetry) 글\n";

        assertThat(ReadmeTailSelector.select(readme, readme.indexOf("telemetry")))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[열림](telemetry",
                "a <b telemetry",
                "](telemetry)",
                "<!-- telemetry > 글",
                "Map<String, telemetry>",
                "访问 https://a.b，telemetry",
                "| https://a.b|telemetry |",
                "(https://a.b)telemetry"
            })
    void 링크도_태그도_주소도_아닌_글의_낱말은_놓치지_않는다(String text) {
        assertThat(bodies("## Usage\n글 " + text + "\n\n닫는 글) > ]\n")).containsExactly("글 " + text);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "![그림](a.png)",
                "[![그림](a.png)](https://a.b/c)",
                "<br>",
                "<img src=\"a.png\">",
                "&nbsp;",
                "https://a.b/c",
                "[](x)"
            })
    void 그림이나_태그뿐인_줄은_문단을_나누지_않는다(String only) {
        String paragraph = "앞 글\n" + only + "\ntelemetry\n" + only + "\n뒤 글";

        assertThat(bodies("## Usage\n글\n\n" + paragraph + "\n\n글\n")).containsExactly(paragraph);
        assertThat(tail("## Usage\ncommercial\n\n" + only + "\n\nlicense\n")).isEmpty();
    }

    @Test
    void 링크와_태그가_든_긴_줄도_원문의_자리로_낱말_둘레를_자른다() {
        String unit = "[글](https://a.b/c)&nbsp;<b>글</b>![그림](a.png)";
        String before = unit.repeat(40);
        String line = before + "commercial&nbsp;[license](https://a.b/c)" + unit.repeat(40);

        assertThat(only(line))
                .isEqualTo(new Part(
                        "Usage", line.substring(before.length() - 200, before.length() + 400), line.length(), false));
    }

    @Test
    void 무작위_글에서_링크를_같은_길이의_글자로_바꿔도_고른_자리가_같다() {
        List<String> noise =
                List.of("![그림](a.png)", "[글](https://a.b/c)", "<br>", "&nbsp;", "(https://a.b/c)", "<b>글</b>");
        List<String> plain = List.of("글 ", "\n", "\n\n", "| 칸 |", "telemetry ", " license key ", "가".repeat(150));
        Random random = new Random(132);
        for (int round = 0; round < 300; round++) {
            StringBuilder linked = new StringBuilder("## Usage\n");
            StringBuilder replaced = new StringBuilder(linked);
            for (int i = random.nextInt(5, 120); i > 0; i--) {
                boolean link = random.nextBoolean();
                List<String> from = link ? noise : plain;
                String piece = from.get(random.nextInt(from.size()));
                String mark = link ? "#" + i : "";
                linked.append(mark).append(piece);
                replaced.append(mark).append(link ? "." + "나".repeat(piece.length() - 2) + "." : piece);
            }
            List<Part> expected = tail(replaced.toString());
            List<Part> actual = tail(linked.toString());

            assertThat(actual).as("%d번째 글", round).hasSameSizeAs(expected);
            for (int i = 0; i < actual.size(); i++) {
                int at = replaced.indexOf(expected.get(i).body());
                assertThat(actual.get(i).fullLength()).isEqualTo(expected.get(i).fullLength());
                assertThat(actual.get(i).fromStart()).isEqualTo(expected.get(i).fromStart());
                assertThat(actual.get(i).body())
                        .hasSameSizeAs(expected.get(i).body())
                        .isEqualTo(
                                linked.substring(at, at + expected.get(i).body().length()));
            }
        }
    }

    // ── 공백과 붙임표 ──────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "opt out",
                "opt-out",
                "opt‐out",
                "opt‑out",
                "opt\nout",
                "opt-**out**",
                "**opt** out",
                "third party server",
                "third-party-server",
                "third‑party servers",
                "non commercial",
                "usage based",
                "not production ready",
                "macOS only",
                "enterprise plan",
                "enterprise-plan",
                "leaves-your-machine",
                "your-own-API-key"
            })
    void 언급의_낱말_사이는_공백이든_붙임표_하나든_같다(String mention) {
        assertThat(bodies("## Usage\nYou can " + mention + " at any time\n"))
                .containsExactly("You can " + mention + " at any time");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"optout", "opt**out**", "opt - out", "opt -out", "opt- out", "opt--out", "opt – out", "opt–out"})
    void 붙여_쓴_것과_띄운_줄표는_언급이_아니다(String text) {
        assertThat(tail("## Usage\nYou can " + text + " at any time\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Threat‑model", "Trust‐boundary", "API-keys", "Your-data", "Known-issues", "Free-tier"})
    void 소제목의_낱말_사이도_붙임표와_공백이_같다(String heading) {
        assertThat(headings("## " + heading + "\n글\n")).containsExactly(heading);
        assertThat(tail("## " + heading.replaceAll("[-‐‑]", " - ") + "\n글\n")).isEmpty();
        assertThat(tail("## " + heading.replaceAll("[-‐‑]", "") + "\n글\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Star-History", "Release-notes", "What's-new", "New-in 2.0", "Supported‑by"})
    void 빼는_소제목의_낱말_사이도_붙임표와_공백이_같다(String heading) {
        assertThat(tail("## " + heading + "\ntelemetry\n### Privacy\n글\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"API-security", "AI‑security"})
    void 보안에서_빼는_이름의_낱말_사이도_붙임표와_공백이_같다(String heading) {
        assertThat(tail("## " + heading + "\n글\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Rate limits", "Rate-limits", "Usage‑limits"})
    void 붙임표로_이은_사용_한도는_제한이_아니라_요금이다(String heading) {
        String body = "\n" + "가".repeat(2_000) + "\n";

        assertThat(headings("## " + heading + body + "## License" + body + "## Privacy" + body + "## Security" + body))
                .containsExactly(heading, "License", "Privacy");
    }

    @Test
    void 여덟_낱말은_공백으로만_센다() {
        assertThat(headings("## one two three four five opt-out pricing\n글\n")).hasSize(1);
        assertThat(headings("## one two three four five opt out pricing\n글\n")).isEmpty();
    }

    // ── 울타리와 주석 ─────────────────────────────────────────

    @ParameterizedTest
    @ValueSource(
            strings = {
                "```bash\n# License\n\ntelemetry\n```\n",
                "<!--\n# License\n\ntelemetry\n-->\n",
                "~~~\n# License\n~~~\n"
            })
    void 울타리와_주석_안에서는_소제목도_언급도_고르지_않는다(String block) {
        assertThat(tail("## Usage\n글\n" + block + "글\n")).isEmpty();
        assertThat(bodies("## Usage\n" + block + "telemetry\n")).containsExactly("telemetry");
    }

    @Test
    void 닫히지_않은_울타리와_주석_뒤는_놓치지_않는다() {
        assertThat(headings("## Usage\n```\n글\n<!-- 글\n## License\nMIT\n")).containsExactly("License");
    }

    // ── 한도와 차례 ───────────────────────────────────────────

    @Test
    void 한_곳은_2000자_모두_6000자를_넘지_않고_다른_주제의_첫_부분이_먼저다() {
        String tail =
                ("## License\n" + "가".repeat(3_000) + "\n").repeat(5) + "## Limitations\n" + "나".repeat(3_000) + "\n";

        List<Part> parts = tail(tail);

        assertThat(parts).extracting(Part::heading).containsExactly("License", "License", "Limitations");
        assertThat(parts).allSatisfy(part -> {
            assertThat(part.body()).hasSize(2_000);
            assertThat(part.fullLength()).isEqualTo(3_000);
        });
    }

    @Test
    void 주제의_차례대로_자리를_주고_결과는_README에_나온_순서다() {
        String body = "\n" + "가".repeat(2_000) + "\n";

        assertThat(headings("## Limits" + body + "## Requirements" + body + "## Security" + body + "## Privacy" + body
                        + "## Pricing" + body + "## License" + body))
                .containsExactly("Privacy", "Pricing", "License");
        assertThat(headings("## Limits" + body + "## Requirements" + body + "## Security" + body))
                .containsExactly("Limits", "Requirements", "Security");
    }

    @Test
    void 자기_소제목이_물려받은_곳보다_먼저이고_언급은_마지막이다() {
        String body = "\n" + "가".repeat(2_000) + "\n";

        assertThat(headings("## Usage\ntelemetry\n## License" + body + "### Terms" + body + "## Limits" + body
                        + "## Warnings" + body))
                .containsExactly("License", "Limits", "Warnings");
        assertThat(headings("## Usage\ntelemetry\n## License" + body + "### Terms" + body))
                .containsExactly("Usage", "License", "Terms");
    }

    @ParameterizedTest
    @CsvSource({"1800,200", "1801,0"})
    void 남은_자리가_200자보다_짧으면_잘릴_곳은_건너뛰고_들어가는_다음_곳을_본다(int used, int cut) {
        String tail = ("## License\n" + "가".repeat(2_000) + "\n").repeat(2) + "## License\n" + "가".repeat(used)
                + "\n## License\n" + "나".repeat(500) + "\n## License\n" + "다".repeat(150) + "\n";

        List<Part> parts = tail(tail);

        assertThat(parts).hasSize(4);
        assertThat(parts.getLast().body()).isEqualTo(cut == 0 ? "다".repeat(150) : "나".repeat(200));
    }

    @Test
    void 전체_한도는_앞부분_길이의_10분의_3이다() {
        String readme = "가".repeat(9_999) + "\n" + ("## License\n" + "가".repeat(3_000) + "\n").repeat(4);

        assertThat(chars(ReadmeTailSelector.select(readme, 10_000))).isEqualTo(3_000);
    }

    @ParameterizedTest
    @ValueSource(strings = {"😀", "👨‍👩‍👧‍👦", "👍🏽", "🇰🇷", "❤️"})
    void 이모지의_한가운데서_자르지_않는다(String emoji) {
        for (int before = 2_000 - emoji.length(); before <= 2_000; before++) {
            String body = tail("## License\n" + "가".repeat(before) + emoji + "나".repeat(100) + "\n")
                    .getFirst()
                    .body();
            boolean fits = before + emoji.length() <= 2_000;
            assertThat(body).isEqualTo("가".repeat(before) + (fits ? emoji : ""));
        }
    }

    @Test
    void 앞부분에서_빠진_이모지는_뒤쪽에_온전히_들어간다() {
        String readme = "## License\n" + "가".repeat(100) + "😀나";

        assertThat(ReadmeTailSelector.select(readme, readme.indexOf("나") - 1))
                .containsExactly(new Part("License", "😀나", 3, true));
    }

    @Test
    void 한_글자로_이어진_이모지가_한도보다_길어도_서로게이트_짝은_지킨다() {
        assertThat(bodies("## License\n" + "👨‍".repeat(1_500) + "\n"))
                .singleElement()
                .satisfies(body -> {
                    assertThat(body.length()).isBetween(1_999, 2_000);
                    assertThat(Character.isHighSurrogate(body.charAt(body.length() - 1)))
                            .isFalse();
                });
    }

    // ── 처리 시간 ────────────────────────────────────────────

    static Stream<Arguments> hostileReadmes() {
        return Stream.of(
                hostile("닫히지 않은 울타리", n -> "```js\ntelemetry\n".repeat(n / 16)),
                hostile("닫히지 않은 주석", n -> "<!-- telemetry\n".repeat(n / 15)),
                hostile("닫힌 주석", n -> "<!-- a -->\n".repeat(n / 11)),
                hostile("소제목", n -> "## License\na\n".repeat(n / 13)),
                hostile("깊어지는 소제목", n -> "## Privacy\n### a\n#### b\n".repeat(n / 24)),
                hostile("표 한 개의 줄", n -> "| telemetry | a |\n".repeat(n / 18)),
                hostile("한 줄에 가득한 언급", n -> "telemetry ".repeat(n / 10)),
                hostile("표 한 개의 줄바꿈에 걸친 언급", n -> "data a usage\n".repeat(n / 13)),
                hostile("긴 줄 끝의 언급", n -> "👨‍".repeat(n / 3) + "telemetry"),
                hostile("언급 문단", n -> "telemetry\n\n".repeat(n / 11)),
                hostile("한 줄의 details", n -> "<summary>a</summary></details>".repeat(n / 30)),
                hostile("겹친 details", n -> "<summary>a</summary>".repeat(n / 31) + "</details>b".repeat(n / 31)),
                hostile("짝 없는 낱말", n -> "not ".repeat(n / 4)),
                hostile("낱말 뒤의 공백", n -> "not" + " ".repeat(n)),
                hostile("낱말 뒤의 꾸밈 기호", n -> "not" + "*".repeat(n)),
                hostile("붙임표로 이은 낱말", n -> "opt-".repeat(n / 4)),
                hostile("한 줄 소제목의 기호", n -> "## " + "!".repeat(n)),
                hostile("한 줄 소제목의 낱말", n -> "## " + "a ".repeat(n / 2)),
                hostile("관사가 든 낱말", n -> "is an ".repeat(n / 6)),
                hostile("줄임말", n -> "isn't a ".repeat(n / 8)),
                hostile("닫히지 않은 링크 주소", n -> "[a](".repeat(n / 4)),
                hostile("닫히지 않은 태그", n -> "<a ".repeat(n / 3)),
                hostile("문자 참조", n -> "&nbsp;".repeat(n / 6)),
                hostile("낱말 뒤의 문자 참조", n -> "not" + "&nbsp;".repeat(n / 6)),
                hostile("붙어 있는 주소", n -> "https://a".repeat(n / 9)),
                hostile("닫히지 않은 괄호가 든 주소", n -> "https://a(".repeat(n / 10)),
                hostile("괄호가 든 주소 하나", n -> "[a](b" + "(c)".repeat(n / 3)),
                hostile("여는 대괄호", n -> "[".repeat(n)),
                hostile("대괄호 쌍", n -> "][".repeat(n / 2)),
                hostile("겹친 대괄호", n -> "[".repeat(n / 5) + "](b)".repeat(n / 5)),
                hostile("링크", n -> "[license](x) ".repeat(n / 13)),
                hostile("이어진 이모지", n -> "## License\n" + "👨‍".repeat(n / 3)));
    }

    static Arguments hostile(String name, IntFunction<String> text) {
        return Arguments.of(name, text);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("hostileReadmes")
    @Timeout(60)
    void 아주_긴_README도_몇_초_안에_끝난다(String name, IntFunction<String> hostile) {
        String readme = longReadme("## Usage\n", hostile.apply(500_000));
        long started = System.nanoTime();
        List<Part> parts = ReadmeTailSelector.select(readme, HEAD);
        Duration took = Duration.ofNanos(System.nanoTime() - started);

        assertThat(took).as(name).isLessThan(Duration.ofSeconds(5));
        assertThat(chars(parts)).isLessThanOrEqualTo(6_000);
    }
}
