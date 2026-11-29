package com.briefwise.research;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.AnchorResolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Checks the committed RAG golden set against the committed filing snapshot (ADR 0034). Plain unit test: no Spring,
 * no database. It guards the labels, not retrieval: every anchor span must exist in its section, questions must not
 * copy the span's wording (which would flatter keyword search), and the case mix must stay as decided.
 */
class RagGoldenSetTest {

    private static final Path GOLDEN = Path.of("../evals/rag_golden.json");
    private static final Path FILINGS = Path.of("../data/filings");
    private static final int COPY_RUN_WORDS = 4;
    private static final int MIN_SPAN_WORDS = 8;
    private static final int MAX_SPAN_WORDS = 40;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final JsonMapper JSON = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    private static Golden golden;
    private static Map<String, Section> sections;

    @BeforeAll
    static void load() throws IOException {
        golden = JSON.readValue(Files.readString(GOLDEN, StandardCharsets.UTF_8), Golden.class);
        sections = new HashMap<>();
        try (Stream<Path> files = Files.walk(FILINGS)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                Snapshot snapshot = JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), Snapshot.class);
                for (SnapshotSection s : snapshot.sections()) {
                    sections.put(key(snapshot.accessionNo(), s.itemId()),
                            new Section(snapshot.ticker(), normalise(s.text())));
                }
            }
        }
    }

    @Test
    void formatVersionAndUniqueIds() {
        assertThat(golden.formatVersion()).isEqualTo(1);
        List<String> ids = golden.cases().stream().map(Case::id).toList();
        assertThat(ids).doesNotHaveDuplicates().allSatisfy(id -> assertThat(id).isNotBlank());
        assertThat(golden.cases()).allSatisfy(c -> assertThat(c.question()).isNotBlank());
    }

    @Test
    void caseMixAsDecided() {
        Map<String, Long> kinds = golden.cases().stream()
                .collect(Collectors.groupingBy(Case::kind, Collectors.counting()));
        assertThat(kinds.keySet()).isSubsetOf("ANSWERABLE", "MULTI_TICKER", "UNANSWERABLE");
        assertThat(golden.cases()).hasSizeBetween(40, 50);
        assertThat(kinds.get("ANSWERABLE")).isBetween(28L, 36L);
        assertThat(kinds.get("MULTI_TICKER")).isBetween(5L, 8L);
        assertThat(kinds.get("UNANSWERABLE")).isBetween(5L, 9L);
    }

    @Test
    void anchorsPerKind() {
        for (Case c : golden.cases()) {
            switch (c.kind()) {
                case "UNANSWERABLE" -> assertThat(c.anchors()).as(c.id()).isEmpty();
                case "MULTI_TICKER" -> {
                    assertThat(c.anchors()).as(c.id()).hasSizeBetween(2, 6);
                    assertThat(c.tickers()).as(c.id()).hasSizeGreaterThanOrEqualTo(2);
                }
                default -> {
                    assertThat(c.anchors()).as(c.id()).hasSizeBetween(1, 3);
                    assertThat(c.tickers()).as(c.id()).hasSize(1);
                }
            }
        }
    }

    @Test
    void everySpanIsInItsSectionAndTicker() {
        List<String> problems = new ArrayList<>();
        for (Case c : golden.cases()) {
            for (Anchor a : c.anchors()) {
                Section section = sections.get(key(a.accessionNo(), a.itemId()));
                if (section == null) {
                    problems.add(c.id() + ": no section " + a.accessionNo() + " " + a.itemId());
                    continue;
                }
                if (!c.tickers().contains(section.ticker())) {
                    problems.add(c.id() + ": anchor of " + section.ticker() + " not in tickers " + c.tickers());
                }
                if (!section.text().contains(normalise(a.span()))) {
                    problems.add(c.id() + ": span not found: " + a.span());
                }
                int words = words(a.span()).size();
                if (words < MIN_SPAN_WORDS || words > MAX_SPAN_WORDS) {
                    problems.add(c.id() + ": span has " + words + " words");
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    /**
     * ADR 0034 update: anchors of one company are alternatives (at most 3), and every company of a case has at least
     * one, or a multi-ticker case could never reach recall 1.
     */
    @Test
    void everyCompanyHasOneToThreeAlternativeAnchors() {
        List<String> problems = new ArrayList<>();
        for (Case c : golden.cases()) {
            if (c.anchors().isEmpty()) {
                continue;
            }
            Map<String, Long> perCompany = c.anchors().stream()
                    .map(a -> sections.get(key(a.accessionNo(), a.itemId())))
                    .filter(java.util.Objects::nonNull)
                    .collect(Collectors.groupingBy(Section::ticker, Collectors.counting()));
            if (!perCompany.keySet().equals(new HashSet<>(c.tickers()))) {
                problems.add(c.id() + ": anchors cover " + perCompany.keySet() + ", tickers " + c.tickers());
            }
            perCompany.forEach((ticker, n) -> {
                if (n > 3) {
                    problems.add(c.id() + ": " + n + " alternative anchors for " + ticker);
                }
            });
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void questionsDoNotCopyTheSpanWording() {
        List<String> problems = new ArrayList<>();
        for (Case c : golden.cases()) {
            Set<List<String>> questionRuns = runs(words(c.question()));
            for (Anchor a : c.anchors()) {
                Set<List<String>> copied = new HashSet<>(runs(words(a.span())));
                copied.retainAll(questionRuns);
                if (!copied.isEmpty()) {
                    problems.add(c.id() + ": copies " + copied);
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    /** The anchor resolver's own normalisation (ADR 0034), so this check and the eval can never disagree. */
    private static String normalise(String text) {
        return AnchorResolver.normalise(text);
    }

    private static List<String> words(String text) {
        Matcher m = WORD.matcher(Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT));
        List<String> words = new ArrayList<>();
        while (m.find()) {
            words.add(m.group());
        }
        return words;
    }

    private static Set<List<String>> runs(List<String> words) {
        Set<List<String>> runs = new HashSet<>();
        for (int i = 0; i + COPY_RUN_WORDS <= words.size(); i++) {
            runs.add(List.copyOf(words.subList(i, i + COPY_RUN_WORDS)));
        }
        return runs;
    }

    private static String key(String accessionNo, String itemId) {
        return accessionNo + "|" + itemId;
    }

    record Golden(int formatVersion, List<Case> cases) {
    }

    record Case(String id, String question, String kind, List<String> tickers, List<Anchor> anchors, String note) {
    }

    record Anchor(String accessionNo, String itemId, String span) {
    }

    record Snapshot(String ticker, String accessionNo, List<SnapshotSection> sections) {
    }

    record SnapshotSection(String itemId, String title, String text) {
    }

    record Section(String ticker, String text) {
    }
}
