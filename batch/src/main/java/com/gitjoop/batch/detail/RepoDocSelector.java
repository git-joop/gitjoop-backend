package com.gitjoop.batch.detail;

import com.gitjoop.core.repo.RepoDocumentKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class RepoDocSelector {

    static final long MIN_BYTES = 500;
    static final long MAX_BYTES = 200_000;
    static final int MAX_DEPTH_IN_DOCS = 2;
    static final int MIN_CHARS_BESIDES_REPORTING_AT_ROOT = 1_500;
    static final int MIN_CHARS_BESIDES_REPORTING_IN_FOLDER = 500;

    private static final Set<String> EXTENSIONS = Set.of("md", "mdx", "markdown", "rst", "adoc", "txt");
    private static final Set<String> DOC_FOLDERS = Set.of("docs", "doc", "documentation");
    private static final Set<String> ENGLISH_FOLDERS = Set.of("en", "en-us");
    private static final Set<String> FOLDER_PAGES = Set.of("readme", "index");

    private static final Set<String> SKIPPED_FOLDERS = Set.of(
            "node_modules",
            "vendor",
            "vendors",
            "third_party",
            "third-party",
            "thirdparty",
            "external",
            "test",
            "tests",
            "testing",
            "__tests__",
            "testdata",
            "fixtures",
            "dist",
            "build",
            "target",
            "archive",
            "archived",
            "legacy",
            "deprecated");
    private static final Set<String> SKIPPED_BEFORE_DOCS = Set.of("plugins", "skills", "examples");
    private static final Set<String> SKIPPED_IN_DOCS = Set.of(
            "rfc",
            "rfcs",
            "adr",
            "adrs",
            "proposals",
            "plan",
            "plans",
            "notes",
            "research",
            "internal",
            "internals",
            "i18n",
            "locales",
            "translations",
            "changelog",
            "changelogs",
            "releases",
            "release-notes",
            "blog",
            "news",
            "bug-reproductions",
            "benchmarks",
            "draft",
            "drafts",
            "design",
            "designs",
            "contributor",
            "contributors",
            "contributing",
            "maintainers",
            "development",
            "api",
            "reference",
            "audits",
            "reports",
            "templates");
    private static final Set<String> SKIPPED_NAMES = Set.of(
            "changelog",
            "changes",
            "history",
            "release-notes",
            "contributing",
            "contributors",
            "code-of-conduct",
            "license",
            "licence",
            "copying",
            "notice",
            "authors",
            "maintainers",
            "codeowners",
            "governance",
            "agents",
            "claude",
            "gemini",
            "llms",
            "roadmap",
            "todo",
            "development");
    private static final String SKIPPED_ROOT_NAME = "security-context";
    private static final Pattern YEAR_MONTH = Pattern.compile("(?<!\\d)(?:19|20)\\d{2}-(?:0[1-9]|1[0-2])(?!\\d)");

    private static final Set<String> SECURITY_WORDS = Set.of(
            "security",
            "permission",
            "permissions",
            "privacy",
            "sandbox",
            "sandboxing",
            "telemetry",
            "data-usage",
            "data-handling",
            "data-retention",
            "safety",
            "threat-model",
            "trust-model",
            "containerization");
    private static final Set<String> COST_WORDS = Set.of(
            "pricing",
            "billing",
            "cost",
            "costs",
            "usage-limit",
            "usage-limits",
            "rate-limit",
            "rate-limits",
            "limits",
            "quota",
            "quotas",
            "subscription",
            "subscriptions",
            "plans",
            "usage-credits",
            "api-credits",
            "ai-credits",
            "token-usage",
            "usage-tracking");
    private static final Set<String> FAQ_WORDS =
            Set.of("faq", "faqs", "troubleshooting", "known-issues", "limitations");
    private static final Set<String> START_NAMES = Set.of(
            "quickstart",
            "quick-start",
            "getting-started",
            "get-started",
            "first-steps",
            "first-session",
            "tutorial",
            "usage",
            "user-guide",
            "guide",
            "how-it-works",
            "overview",
            "introduction",
            "intro",
            "concepts",
            "core-concepts");
    private static final Set<String> EXAMPLE_NAMES =
            Set.of("example", "examples", "demos", "showcase", "cookbook", "recipes", "samples", "use-cases");

    private static final List<String> REPORT_WORDS =
            List.of("report", "disclos", "vulnerab", "报告", "漏洞", "신고", "취약점", "報告", "脆弱性");
    private static final Pattern REPORT_HEADING = Pattern.compile("(?<![a-z0-9])(?:"
            + "(?:disclos|vulnerabilit|acknowledg|thank|bount|advisor)[a-z]*+"
            + "|(?:report(?:s|ing|er)?|response|timeline|supported versions|severity|scope|safe harbor|recognition"
            + "|hall of fame|pgp|cves?|what to include|what to expect|required information|classification)"
            + "(?![a-z0-9]))"
            + "|报告|漏洞|披露|报送|范围|신고|취약점|脆弱性|報告|開示");

    private static final String TRANSLATED = "(?:zh|cn|ja|jp|ko|kr|tw|pt|br|es|fr|de|ru|it|tr|vi|id|pl|uk|ar|hi|nl|cs"
            + "|th|fa|he|sv|da|fi|nb|nn|el|hu|ro|bn|ca|sk|bg|sr|hr|ms|ta|te|ur)"
            + "(?:-(?:hans|hant|latn|cyrl|419|cn|tw|hk|sg|jp|kr|br|pt|es|mx|ar|fr|ca|de|at|ch|it|ru|tr|vn|id|pl|ua"
            + "|sa|in|nl|cz|th|ir|il|se|dk|no|gr|hu|ro|bd)){0,2}";
    private static final Pattern TRANSLATED_FOLDER = Pattern.compile(TRANSLATED);
    private static final Pattern LANGUAGE_SUFFIX =
            Pattern.compile("(.*?)-(?:(?<translated>" + TRANSLATED + ")|en(?:-(?:us|gb))?)");

    private static final Comparator<Doc> ORDER = Comparator.comparing((Doc doc) -> !doc.linked())
            .thenComparing(doc -> !doc.exact())
            .thenComparingInt(doc -> doc.place().docsDepth())
            .thenComparingInt(doc -> doc.place().depthInDocs())
            .thenComparingInt(doc -> doc.path().length())
            .thenComparing(Doc::path);

    private RepoDocSelector() {}

    static List<RepoDocCandidate> select(List<RepoFile> files, String readme, String owner, String name) {
        Set<String> links = ReadmeLinks.paths(readme, owner, name);
        Map<RepoDocumentKind, List<Doc>> byKind = new EnumMap<>(RepoDocumentKind.class);
        for (RepoFile file : files) {
            Doc doc = doc(file, links);
            if (doc != null) {
                byKind.computeIfAbsent(doc.kind(), kind -> new ArrayList<>()).add(doc);
            }
        }
        return byKind.values().stream()
                .flatMap(docs -> oneLanguage(docs.stream().sorted(ORDER).toList()).stream())
                .map(doc -> new RepoDocCandidate(doc.kind(), doc.path()))
                .toList();
    }

    static boolean isUseful(RepoDocCandidate candidate, String content) {
        // PostgreSQL text 칸은 NUL을 받지 않아 문서 하나 때문에 상세 수집 저장이 실패한다.
        return !content.isBlank() && content.indexOf('\0') < 0 && !isMainlyReporting(candidate.path(), content);
    }

    private static boolean isMainlyReporting(String path, String content) {
        if (!withoutLanguage(fileName(path.toLowerCase(Locale.ROOT))).equals("security") || !hasReportWord(content)) {
            return false;
        }
        int minChars = path.contains("/") ? MIN_CHARS_BESIDES_REPORTING_IN_FOLDER : MIN_CHARS_BESIDES_REPORTING_AT_ROOT;
        return charsBesidesReporting(content.replace("\r\n", "\n")) < minChars;
    }

    private static int charsBesidesReporting(String content) {
        List<DocumentOutline.Section> sections = DocumentOutline.of(content).sections();
        boolean reportHeading = sections.stream().anyMatch(RepoDocSelector::isReportSection);
        int chars = 0;
        int reportLevel = Integer.MAX_VALUE;
        for (DocumentOutline.Section section : sections) {
            if (section.level() > reportLevel) {
                continue;
            }
            boolean report = isReportSection(section);
            reportLevel = report && section.level() > 1 ? section.level() : Integer.MAX_VALUE;
            if (!report) {
                String body = content.substring(section.bodyStart(), section.end());
                chars += (reportHeading ? body : withoutReportParagraphs(body))
                        .strip()
                        .length();
            }
        }
        return chars;
    }

    private static boolean isReportSection(DocumentOutline.Section section) {
        return REPORT_HEADING.matcher(section.title().toLowerCase(Locale.ROOT)).find();
    }

    private static String withoutReportParagraphs(String body) {
        StringBuilder rest = new StringBuilder();
        StringBuilder paragraph = new StringBuilder();
        for (String line : body.split("(?<=\n)", -1)) {
            paragraph.append(line);
            if (line.isBlank()) {
                appendUnlessReporting(rest, paragraph);
            }
        }
        appendUnlessReporting(rest, paragraph);
        return rest.toString();
    }

    private static void appendUnlessReporting(StringBuilder rest, StringBuilder paragraph) {
        if (!hasReportWord(paragraph.toString())) {
            rest.append(paragraph);
        }
        paragraph.setLength(0);
    }

    private static boolean hasReportWord(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return REPORT_WORDS.stream().anyMatch(lower::contains);
    }

    private static List<Doc> oneLanguage(List<Doc> sorted) {
        List<Doc> originals = sorted.stream().filter(doc -> !doc.translated()).toList();
        return originals.isEmpty() ? sorted.subList(0, 1) : originals;
    }

    private static @Nullable Doc doc(RepoFile file, Set<String> links) {
        if (!file.isRegularFile() || file.size() < MIN_BYTES || file.size() > MAX_BYTES) {
            return null;
        }
        String path = file.path().toLowerCase(Locale.ROOT);
        String[] segments = path.split("/", -1);
        String lastSegment = segments[segments.length - 1];
        if (!EXTENSIONS.contains(lastSegment.substring(lastSegment.lastIndexOf('.') + 1))) {
            return null;
        }
        List<String> folders = List.of(segments).subList(0, segments.length - 1);
        String fileName = fileName(path);
        String ownName = withoutLanguage(fileName);
        boolean folderPage = FOLDER_PAGES.contains(ownName);
        Place place = place(folders, folderPage);
        if (place == null) {
            return null;
        }
        String name = folderPage ? hyphenated(folders.getLast()) : ownName;
        boolean skippedAtRoot = folders.isEmpty() && fileName.equals(SKIPPED_ROOT_NAME);
        if (skippedAtRoot || isSkippedName(fileName) || isSkippedName(name)) {
            return null;
        }
        String topic = withoutNumber(name);
        RepoDocumentKind kind = kind(topic);
        if (kind == null) {
            return null;
        }
        boolean linked = links.contains(path) || (folderPage && links.contains(String.join("/", folders)));
        return new Doc(kind, file.path(), linked, words(kind).contains(topic), place, isTranslated(folders, fileName));
    }

    private static @Nullable Place place(List<String> folders, boolean folderPage) {
        if (folders.stream().anyMatch(folder -> folder.startsWith(".") || SKIPPED_FOLDERS.contains(folder))) {
            return null;
        }
        int docs = lastDocsFolder(folders);
        if (docs >= 0) {
            List<String> inside = folders.subList(docs + 1, folders.size()).stream()
                    .filter(folder -> !ENGLISH_FOLDERS.contains(folder))
                    .toList();
            boolean skipped = folders.subList(0, docs).stream().anyMatch(SKIPPED_BEFORE_DOCS::contains)
                    || inside.stream().anyMatch(SKIPPED_IN_DOCS::contains);
            return skipped || inside.size() > MAX_DEPTH_IN_DOCS ? null : new Place(docs, inside.size());
        }
        if (folders.isEmpty()) {
            return folderPage ? null : new Place(0, 0);
        }
        boolean examplePage = folderPage && EXAMPLE_NAMES.contains(withoutNumber(hyphenated(folders.getLast())));
        return examplePage ? new Place(folders.size() - 1, 0) : null;
    }

    private static int lastDocsFolder(List<String> folders) {
        for (int i = folders.size() - 1; i >= 0; i--) {
            if (DOC_FOLDERS.contains(folders.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isSkippedName(String name) {
        return SKIPPED_NAMES.contains(withoutNumber(name))
                || name.contains("migrat")
                || name.contains("vulnerabilit")
                || YEAR_MONTH.matcher(name).find();
    }

    private static @Nullable RepoDocumentKind kind(String name) {
        for (RepoDocumentKind kind : RepoDocumentKind.values()) {
            Set<String> words = words(kind);
            boolean matches = switch (kind) {
                case SECURITY, COST, FAQ -> words.stream().anyMatch(word -> hasWord(name, word));
                case START, EXAMPLE -> words.contains(name);
            };
            if (matches) {
                return kind;
            }
        }
        return null;
    }

    private static Set<String> words(RepoDocumentKind kind) {
        return switch (kind) {
            case SECURITY -> SECURITY_WORDS;
            case COST -> COST_WORDS;
            case FAQ -> FAQ_WORDS;
            case START -> START_NAMES;
            case EXAMPLE -> EXAMPLE_NAMES;
        };
    }

    private static boolean hasWord(String name, String word) {
        return ("-" + name + "-").contains("-" + word + "-");
    }

    private static boolean isTranslated(List<String> folders, String fileName) {
        if (folders.stream()
                .anyMatch(
                        folder -> TRANSLATED_FOLDER.matcher(hyphenated(folder)).matches())) {
            return true;
        }
        Matcher suffix = LANGUAGE_SUFFIX.matcher(fileName);
        return suffix.matches() && suffix.group("translated") != null;
    }

    private static String withoutLanguage(String fileName) {
        Matcher suffix = LANGUAGE_SUFFIX.matcher(fileName);
        return withoutNumber(suffix.matches() ? suffix.group(1) : fileName);
    }

    private static String fileName(String path) {
        String file = path.substring(path.lastIndexOf('/') + 1);
        int dot = file.lastIndexOf('.');
        return hyphenated(dot < 0 ? file : file.substring(0, dot));
    }

    private static String hyphenated(String text) {
        return text.replaceAll("[\\s_.-]+", "-").replaceAll("^-|-$", "");
    }

    private static String withoutNumber(String name) {
        return name.replaceFirst("^\\d{1,3}-", "");
    }

    private record Place(int docsDepth, int depthInDocs) {}

    private record Doc(
            RepoDocumentKind kind, String path, boolean linked, boolean exact, Place place, boolean translated) {}
}
