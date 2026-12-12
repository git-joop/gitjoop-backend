package com.gitjoop.batch.describe;

import com.gitjoop.batch.analyze.AnalysisPrompt;
import com.gitjoop.batch.analyze.LlmRequest;
import com.gitjoop.core.describe.RepoDescriptionContent;
import com.gitjoop.core.intro.DetailDoc;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class DescribePrompt {

    static final String DESCRIBE_SYSTEM_RESOURCE = "describe/describe-system.txt";
    static final String DESCRIBE_SCHEMA_RESOURCE = "describe/describe-schema.json";
    static final String JUDGE_SYSTEM_RESOURCE = "describe/judge-system.txt";
    static final String JUDGE_SCHEMA_RESOURCE = "describe/judge-schema.json";

    public static final String DESCRIBE_SYSTEM_PROMPT =
            resource(DESCRIBE_SYSTEM_RESOURCE) + AnalysisPrompt.DELIMITER_RULE + "\n";
    public static final String DESCRIBE_SCHEMA = resource(DESCRIBE_SCHEMA_RESOURCE);
    public static final String JUDGE_SYSTEM_PROMPT =
            resource(JUDGE_SYSTEM_RESOURCE) + AnalysisPrompt.DELIMITER_RULE + "\n";
    public static final String JUDGE_SCHEMA = resource(JUDGE_SCHEMA_RESOURCE);

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final int maxInputChars;

    public DescribePrompt(int maxInputChars) {
        this.maxInputChars = maxInputChars;
    }

    LlmRequest describe(DescribeInput in) {
        return new LlmRequest(
                DESCRIBE_SYSTEM_PROMPT, describeUserPrompt(in), DESCRIBE_SCHEMA, AnalysisPrompt.MAX_TOKENS);
    }

    LlmRequest judge(String fullName, String readmeDiff, RepoDescriptionContent current) {
        return new LlmRequest(
                JUDGE_SYSTEM_PROMPT,
                judgeUserPrompt(fullName, readmeDiff, current),
                JUDGE_SCHEMA,
                AnalysisPrompt.MAX_TOKENS);
    }

    String describeUserPrompt(DescribeInput in) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 할 일\n");
        if (in.current() == null) {
            sb.append("레포 설명을 처음 써. changeNote는 null로 둬.\n");
        } else {
            sb.append("지금 레포 설명을 README에 맞게 고쳐 써. 칸을 모두 다시 쓰고, changeNote에 바뀐 점을 한 줄로 써.\n");
        }

        sb.append("\n## 레포 기본 정보\n");
        sb.append("- 이름: ").append(line(in.fullName())).append('\n');
        sb.append("- GitHub 설명: ").append(line(orNone(in.githubDescription()))).append('\n');
        sb.append("- 토픽: ")
                .append(in.topics().isEmpty() ? "(없음)" : line(String.join(", ", in.topics())))
                .append('\n');
        sb.append("- 주 언어: ").append(line(orNone(in.language()))).append('\n');
        sb.append("- 라이선스: ")
                .append(line(license(in.licenseName(), in.licenseSpdx())))
                .append('\n');

        sb.append("\n## README\n");
        sb.append(
                        in.readme().isBlank()
                                ? "(README 없음)"
                                : AnalysisPrompt.wrap(AnalysisPrompt.TAG_README, null, in.readme(), maxInputChars))
                .append('\n');

        RepoDescriptionContent current = in.current();
        if (current != null) {
            sb.append("\n## 지금 레포 설명 (JSON)\n");
            sb.append(currentJson(current)).append('\n');
            sb.append("\n## README 바뀐 부분 (지금 레포 설명의 바탕 README와 비교, unified diff)\n");
            sb.append(diff(in.readmeDiff())).append('\n');
        }
        return sb.toString();
    }

    String judgeUserPrompt(String fullName, String readmeDiff, RepoDescriptionContent current) {
        return "## 레포\n- 이름: " + fullName + "\n"
                + "\n## README 바뀐 부분 (지금 레포 설명의 바탕 README와 비교, unified diff)\n"
                + diff(readmeDiff) + "\n"
                + "\n## 지금 레포 설명 (JSON)\n"
                + currentJson(current) + "\n";
    }

    private String diff(@Nullable String readmeDiff) {
        return readmeDiff == null || readmeDiff.isBlank()
                ? "(바뀐 부분 없음)"
                : AnalysisPrompt.wrap(AnalysisPrompt.TAG_README_DIFF, null, readmeDiff, maxInputChars);
    }

    static String currentJson(RepoDescriptionContent c) {
        ObjectNode root = JSON.createObjectNode();
        root.put("summary", c.summary());
        c.features().forEach(root.putArray("features")::add);
        root.put("category", c.category().name());
        c.what().forEach(root.putArray("what")::add);
        ObjectNode how = root.putObject("how");
        c.how().paragraphs().forEach(how.putArray("paragraphs")::add);
        if (c.how().flow() == null) {
            how.putNull("flow");
        } else {
            ArrayNode flow = how.putArray("flow");
            for (DetailDoc.FlowStep step : c.how().flow()) {
                flow.addObject().put("name", step.name()).put("description", step.description());
            }
        }
        c.who().forEach(root.putArray("who")::add);
        return AnalysisPrompt.neutralize(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(root));
    }

    private static String license(@Nullable String name, @Nullable String spdx) {
        if (name == null || name.isBlank()) {
            return orNone(spdx);
        }
        return spdx == null || spdx.isBlank() || spdx.equals(name) ? name : name + " (" + spdx + ")";
    }

    private static String line(String s) {
        return AnalysisPrompt.neutralize(s.replaceAll("\\s+", " "));
    }

    private static String orNone(@Nullable String s) {
        return s == null || s.isBlank() ? "(없음)" : s.strip();
    }

    private static String resource(String path) {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("레포 설명 프롬프트 파일(" + path + ")을 읽을 수 없습니다.", e);
        }
    }
}
