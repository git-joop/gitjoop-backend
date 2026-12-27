package com.gitjoop.batch.detail;

import java.text.BreakIterator;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

public final class ReadmeTailSelector {

    static final int MAX_SECTION_CHARS = 2_000;
    static final int MAX_MENTION_CHARS = 600;
    static final int MAX_ALL_MENTION_CHARS = 1_800;
    static final int MIN_CUT_CHARS = 200;
    static final int MAX_HEADING_CHARS = 100;
    static final int MAX_WORD_SHIFT = 40;
    static final int SENTENCE_WORDS = 8;

    private static final int TITLE_LEVEL = 1;

    public record Part(String heading, String body, int fullLength, boolean fromStart) {}

    private enum Topic {
        LICENSE(
                "licen[sc]e|licensing|licensed|enterprise(?: edition)?|commercial(?: use)?",
                "许可|协议|授权|授權|許可|ライセンス|라이선스|라이센스",
                "(?:commercial|enterprise|paid|proprietary|separate) license(?: key)?|license key|non-commercial"
                        + "|commercially licensed|commercial use|not (?:covered|licensed) under"),
        COST(
                "pricing|prices?|billing|costs?|paid|subscriptions?|quotas?|usage limits?|rate limits?|spend(?:ing)?"
                        + "|free tier|plans",
                "价格|價格|定价|收费|费用|費用|料金|요금|비용|가격",
                "(?:enterprise|paid|pro|team) (?:plan|tier)s?|paid (?:version|feature|account|subscription)s?"
                        + "|subscription(?: quota)?|free tier|per month|costs? money|usage-based|billed|credit card"),
        DATA(
                "privacy|telemetry|gdpr|(?:your|user|usage|personal) data"
                        + "|data (?:collection|usage|handling|retention|sharing|privacy|processing)|usage statistics",
                "隐私|隱私|遥测|数据收集|プライバシー|テレメトリ|개인정보|텔레메트리|데이터 수집",
                "telemetry|usage data|usage statistics|opt out|personal data|email address(?:es)?|data collection"
                        + "|leaves? your (?:machine|device|computer|network)|never leaves?|third-party servers?"),
        SECURITY(
                "security|permissions?|sandbox(?:ing)?|safety|trust (?:model|boundary)|threat model|api keys?"
                        + "|authentication",
                "安全|权限|權限|セキュリティ|権限|보안|권한",
                "root access|full access|sandbox disabled|without (?:a )?sandbox|arbitrary (?:code|command)s?"
                        + "|runs? as root|(?:needs?|requires?) (?:an )?api key|your own api key|api key (?:is )?required"),
        ENV(
                "requirements?|prerequisites?|hardware|supported (?:platforms|systems|devices|os)",
                "环境要求|系统要求|前置|依赖|必要|動作環境|요구 사항|필요한 환경|사전 준비",
                "(?:linux|macos|windows)-only|only (?:works|runs|available) on"
                        + "|requires? (?:an )?(?:nvidia|gpu|cuda|docker|python|node|macos|windows|linux|android|ios)"),
        LIMIT(
                "limitations?|limits|caveats?|known issues?|disclaimers?|legal|ethical|responsible use|warnings?"
                        + "|not supported|important notes?",
                "限制|免责|免責|局限|已知问题|制限|注意事項|제한|한계|주의",
                "not (?:yet )?supported|not production-ready|not recommended for production|no supported way"
                        + "|does not support|known limitations?|(?:is|are|remains|still) experimental"
                        + "|experimental (?:feature|support)s?");

        private static final String MENTION_GAP = "(?:[*_`]*+\\s[\\s*_`]*+|[*_`]*+[-\\u2010\\u2011][*_`]*+)";

        private final Pattern heading;
        private final Pattern mention;

        Topic(String headingWords, String otherHeadingWords, String mentions) {
            this.heading = Pattern.compile(words(headingWords) + "|" + otherHeadingWords, Pattern.CASE_INSENSITIVE);
            this.mention = Pattern.compile(
                    words(mentions.replaceAll("[ -]", Matcher.quoteReplacement(MENTION_GAP))),
                    Pattern.CASE_INSENSITIVE);
        }
    }

    private static final Pattern SKIPPED_HEADING = Pattern.compile(
            words("contribut[a-z]*+|contributors?|developing|development|developers?|sponsors?|supported by|backers"
                            + "|supporters|acknowledge?ments?|credits?|star history|changelog|release notes"
                            + "|what['’]s new|new in|roadmap|citations?|cite")
                    + "|贡献|贊助|赞助|致谢|更新日志|스폰서|기여|貢献|謝辞|スポンサー",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SECURITY_FEATURE_HEADING = Pattern.compile(
            words("tools?|testing|skills?|web|cloud|applications?|passwords?|api security|ai security"),
            Pattern.CASE_INSENSITIVE);

    private record Scope(@Nullable Topic topic, boolean skipped) {}

    private record Ancestor(int level, Scope scope) {}

    private record Place(String title, @Nullable Topic own, Scope scope, List<DocumentOutline.Span> bodies) {}

    private record Candidate(Topic topic, String heading, int start, String text, int mention) {}

    private record Picked(int start, Part part) {}

    private final String readme;
    private final int tailStart;
    private final List<Picked> picked = new ArrayList<>();
    private int room;

    private ReadmeTailSelector(String readme, int headLength) {
        this.readme = readme;
        this.tailStart = withoutHalfPair(readme, headLength);
        this.room = (int) (headLength * 3L / 10);
    }

    public static List<Part> select(String readme, int headLength) {
        return readme.length() <= headLength ? List.of() : new ReadmeTailSelector(readme, headLength).select();
    }

    private List<Part> select() {
        DocumentOutline outline = DocumentOutline.of(readme);
        List<Candidate> own = new ArrayList<>();
        List<Candidate> inherited = new ArrayList<>();
        List<Candidate> mentions = new ArrayList<>();
        String visible = visible(outline.hidden());
        for (Place place : places(outline.sections())) {
            Topic topic = place.scope().topic();
            if (place.own() != null) {
                addSection(own, place.own(), place);
            } else if (topic != null) {
                addSection(inherited, topic, place);
            } else if (!place.scope().skipped()) {
                place.bodies().forEach(body -> addMentions(mentions, place.title(), body, visible));
            }
        }
        pick(own, MAX_SECTION_CHARS, room);
        pick(inherited, MAX_SECTION_CHARS, room);
        pick(mentions, MAX_MENTION_CHARS, MAX_ALL_MENTION_CHARS);
        return picked.stream()
                .sorted(Comparator.comparingInt(Picked::start))
                .map(Picked::part)
                .toList();
    }

    private List<Place> places(List<DocumentOutline.Section> sections) {
        List<Place> places = new ArrayList<>();
        Map<String, Place> latest = new HashMap<>();
        Deque<Ancestor> ancestors = new ArrayDeque<>();
        for (DocumentOutline.Section section : sections) {
            String heading = section.level() + " " + section.title();
            Place place = section.start() == section.bodyStart() ? latest.get(heading) : null;
            if (place == null) {
                while (!ancestors.isEmpty() && ancestors.peek().level() >= section.level()) {
                    ancestors.pop();
                }
                Scope above = ancestors.isEmpty()
                        ? new Scope(null, false)
                        : ancestors.peek().scope();
                place = place(section.title(), above);
                places.add(place);
                latest.put(heading, place);
                if (section.level() > TITLE_LEVEL) {
                    ancestors.push(new Ancestor(section.level(), place.scope()));
                }
            }
            if (section.end() > tailStart) {
                place.bodies().add(new DocumentOutline.Span(Math.max(section.bodyStart(), tailStart), section.end()));
            }
        }
        return places;
    }

    private static Place place(String title, Scope above) {
        boolean sentence = isSentence(title);
        boolean license = !sentence && isAbout(Topic.LICENSE, title);
        boolean skipped =
                above.skipped() || (!license && SKIPPED_HEADING.matcher(title).find());
        Topic own = license ? Topic.LICENSE : sentence || skipped ? null : topic(title);
        Topic topic = own != null ? own : above.topic();
        return new Place(title, own, new Scope(skipped ? null : topic, skipped), new ArrayList<>());
    }

    private static boolean isSentence(String title) {
        return Arrays.stream(title.split(" ", -1))
                        .filter(word -> word.codePoints().anyMatch(Character::isLetterOrDigit))
                        .count()
                >= SENTENCE_WORDS;
    }

    private static @Nullable Topic topic(String title) {
        for (Topic topic : Topic.values()) {
            if (isAbout(topic, title)) {
                return topic;
            }
        }
        return null;
    }

    private static boolean isAbout(Topic topic, String title) {
        return topic.heading.matcher(title).find()
                && (topic != Topic.SECURITY
                        || !SECURITY_FEATURE_HEADING.matcher(title).find());
    }

    private void addSection(List<Candidate> candidates, Topic topic, Place place) {
        List<String> texts = place.bodies().stream()
                .map(body -> readme.substring(body.start(), body.end()).strip())
                .filter(text -> !text.isEmpty())
                .toList();
        if (!texts.isEmpty()) {
            candidates.add(new Candidate(
                    topic, place.title(), place.bodies().getFirst().start(), String.join("\n\n", texts), 0));
        }
    }

    private void addMentions(List<Candidate> candidates, String title, DocumentOutline.Span body, String visible) {
        int paragraph = -1;
        int paragraphEnd = -1;
        int line = body.start();
        while (line < body.end()) {
            int next = nextLine(line, body.end());
            if (!visible.substring(line, next).isBlank()) {
                paragraph = paragraph < 0 ? line : paragraph;
                paragraphEnd = next;
            } else if (paragraph >= 0) {
                addMention(candidates, title, paragraph, paragraphEnd, visible);
                paragraph = -1;
            }
            line = next;
        }
        if (paragraph >= 0) {
            addMention(candidates, title, paragraph, paragraphEnd, visible);
        }
    }

    private void addMention(List<Candidate> candidates, String title, int start, int end, String visible) {
        if (readme.substring(start, end).strip().length() > MAX_MENTION_CHARS) {
            addMentioningLines(candidates, title, start, end, visible);
            return;
        }
        for (Topic topic : Topic.values()) {
            Matcher mention = topic.mention.matcher(visible).region(start, end);
            if (mention.find()) {
                candidates.add(mention(topic, title, start, end, mention.start()));
                return;
            }
        }
    }

    private void addMentioningLines(List<Candidate> candidates, String title, int start, int end, String visible) {
        Map<Topic, Deque<DocumentOutline.Span>> mentions = new EnumMap<>(Topic.class);
        for (Topic topic : Topic.values()) {
            Deque<DocumentOutline.Span> found = new ArrayDeque<>();
            Matcher mention = topic.mention.matcher(visible).region(start, end);
            while (mention.find()) {
                found.add(new DocumentOutline.Span(mention.start(), mention.end()));
            }
            mentions.put(topic, found);
        }
        int line = start;
        while (line < end) {
            int next = nextLine(line, end);
            for (Map.Entry<Topic, Deque<DocumentOutline.Span>> entry : mentions.entrySet()) {
                Deque<DocumentOutline.Span> found = entry.getValue();
                while (!found.isEmpty() && found.element().start() < line) {
                    found.remove();
                }
                if (!found.isEmpty() && found.element().start() < next) {
                    int first = found.element().start();
                    while (!found.isEmpty() && found.element().start() < next) {
                        int mentionEnd = found.remove().end();
                        while (next < mentionEnd) {
                            next = nextLine(next, end);
                        }
                    }
                    candidates.add(mention(entry.getKey(), title, line, next, first));
                    break;
                }
            }
            line = next;
        }
    }

    private Candidate mention(Topic topic, String title, int start, int end, int mention) {
        String text = readme.substring(start, end).stripLeading();
        return new Candidate(topic, title, start, text.strip(), mention - (end - text.length()));
    }

    private int nextLine(int from, int end) {
        int newline = readme.indexOf('\n', from, end);
        return newline < 0 ? end : newline + 1;
    }

    private String visible(List<DocumentOutline.Span> hidden) {
        StringBuilder visible = new StringBuilder(readme);
        for (DocumentOutline.Span span : hidden) {
            for (int i = span.start(); i < span.end(); i++) {
                if (visible.charAt(i) != '\n') {
                    visible.setCharAt(i, ' ');
                }
            }
        }
        return visible.toString();
    }

    private void pick(List<Candidate> candidates, int maxChars, int maxAllChars) {
        Map<Topic, Queue<Candidate>> byTopic = new EnumMap<>(Topic.class);
        for (Candidate candidate : candidates) {
            byTopic.computeIfAbsent(candidate.topic(), topic -> new ArrayDeque<>())
                    .add(candidate);
        }
        int left = maxAllChars;
        while (!byTopic.isEmpty()) {
            for (Queue<Candidate> queue : byTopic.values()) {
                left -= pickOne(queue, maxChars, left);
            }
            byTopic.values().removeIf(Queue::isEmpty);
        }
    }

    private int pickOne(Queue<Candidate> queue, int maxChars, int left) {
        int max = Math.min(maxChars, Math.min(left, room));
        while (!queue.isEmpty()) {
            Candidate candidate = queue.remove();
            String text = candidate.text();
            if (text.length() <= max || max >= MIN_CUT_CHARS) {
                int start = windowStart(text, candidate.mention(), max);
                String body = cut(text, start, max);
                picked.add(new Picked(
                        candidate.start(),
                        new Part(cut(candidate.heading(), 0, MAX_HEADING_CHARS), body, text.length(), start == 0)));
                room -= body.length();
                return body.length();
            }
        }
        return 0;
    }

    private static int windowStart(String text, int mention, int max) {
        int start = Math.min(mention - max / 3, text.length() - max);
        if (start <= 0) {
            return 0;
        }
        if (Character.isWhitespace(text.charAt(start - 1))) {
            return start;
        }
        for (int i = start; i < Math.min(start + MAX_WORD_SHIFT, mention); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i + 1;
            }
        }
        BreakIterator characters = characters(text.substring(0, mention));
        return characters.isBoundary(start) ? start : characters.following(start);
    }

    private static String cut(String text, int start, int max) {
        int limit = start + max;
        if (text.length() <= limit) {
            return text.substring(start);
        }
        BreakIterator characters = characters(text.substring(start, Math.min(text.length(), limit + 2)));
        int length = characters.isBoundary(max) ? max : characters.preceding(max);
        return text.substring(start, length > 0 ? start + length : withoutHalfPair(text, limit));
    }

    private static BreakIterator characters(String text) {
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        return characters;
    }

    private static int withoutHalfPair(String text, int end) {
        return end > 0 && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end)) ? end - 1 : end;
    }

    private static String words(String alternatives) {
        return "(?<![a-z0-9])(?:" + alternatives.replace(" ", "[ \\-\\u2010\\u2011]") + ")(?![a-z0-9])";
    }
}
