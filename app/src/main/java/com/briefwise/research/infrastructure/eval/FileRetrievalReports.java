package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.RagGoldenFingerprint;
import com.briefwise.research.domain.model.RetrievalBaseline;
import com.briefwise.research.domain.model.RetrievalCaseResult;
import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalCaseResult.Passage;
import com.briefwise.research.domain.model.RetrievalGate;
import com.briefwise.research.domain.model.RetrievalReport;
import com.briefwise.research.domain.model.RetrievalSummary;
import com.briefwise.research.domain.model.SearchMode;
import com.briefwise.research.domain.port.RetrievalReports;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectWriter;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Retrieval eval reports in {@code results-dir} (ADR 0035): {@code latest.json} (full precision, so it can be
 * committed as {@code baseline.json} unchanged), {@code latest.md} (the table for the PR comment and the misses) and
 * the committed {@code baseline.json}. Pretty JSON with LF line endings on every OS, written atomically. Results hold
 * public filing provenance and metrics only (no chunk text). {@code summaries} and {@code results} are the gated
 * search method's ({@code method}, ADR 0036) with the gated rewrite setting ({@code rewrite}, ADR 0037);
 * {@code comparison} holds the summaries of every method with rewriting off ({@code VECTOR}) and on
 * ({@code VECTOR+REWRITE}). A baseline without {@code method} (before slice 5) was a vector search, one without
 * {@code rewrite} (before slice 6) ran without rewriting.
 */
@Component
class FileRetrievalReports implements RetrievalReports {

    static final String LATEST_JSON = "latest.json";
    static final String LATEST_MD = "latest.md";
    static final String BASELINE_JSON = "baseline.json";
    private static final int MISS_PASSAGES = 3;

    private final Path dir;
    private final JsonMapper json = JsonMapper.builder().build();
    private final ObjectWriter writer;

    FileRetrievalReports(ResearchEvalProperties properties) {
        this.dir = Path.of(properties.resultsDir());
        DefaultIndenter lf = new DefaultIndenter("  ", "\n");
        this.writer = json.writer().with(new DefaultPrettyPrinter().withObjectIndenter(lf).withArrayIndenter(lf));
    }

    @Override
    public Optional<RetrievalBaseline> baseline() {
        Path file = dir.resolve(BASELINE_JSON);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            JsonNode root = json.readTree(Files.readString(file, StandardCharsets.UTF_8));
            JsonNode filtered = root.required("summaries").required(Mode.FILTERED.name());
            JsonNode unfiltered = root.required("summaries").required(Mode.UNFILTERED.name());
            return Optional.of(new RetrievalBaseline(root.required("model").asString(),
                    root.required("chunkerVersion").asString(), root.required("queryProvider").asString(),
                    SearchMode.valueOf(root.path("method").asString(SearchMode.VECTOR.name())),
                    root.path("rewrite").asBoolean(false),
                    new RagGoldenFingerprint(root.required("cases").asInt(), root.required("goldenSha256").asString()),
                    filtered.required("recallAt5").asDouble(), unfiltered.required("recallAt5").asDouble(),
                    filtered.required("mrrAt10").asDouble()));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new IllegalStateException("Invalid retrieval baseline " + file + ": " + e.getMessage(), e);
        }
    }

    @Override
    public void write(RetrievalReport report, RetrievalGate.Result gate) {
        write(LATEST_JSON, writer.writeValueAsString(toJson(report, gate)) + "\n");
        write(LATEST_MD, RetrievalMarkdown.render(report, gate, MISS_PASSAGES));
    }

    private ObjectNode toJson(RetrievalReport report, RetrievalGate.Result gate) {
        ObjectNode root = json.createObjectNode();
        root.put("model", report.model());
        root.put("chunkerVersion", report.chunkerVersion());
        root.put("queryProvider", report.queryProvider());
        root.put("method", report.method().name());
        root.put("rewrite", report.rewrite());
        root.put("cases", report.golden().cases());
        root.put("goldenSha256", report.golden().sha256());
        root.put("ranAt", report.ranAt().toString());
        ObjectNode verdict = root.putObject("gate");
        verdict.put("verdict", gate.verdict().name());
        verdict.put("message", gate.message());
        ObjectNode summaries = root.putObject("summaries");
        for (RetrievalSummary s : report.gatedSummaries()) {
            summary(summaries.putObject(s.mode().name()), s);
        }
        ObjectNode comparison = root.putObject("comparison");
        for (RetrievalSummary s : report.summaries()) {
            ObjectNode method = comparison.has(s.label())
                    ? (ObjectNode) comparison.get(s.label()) : comparison.putObject(s.label());
            summary(method.putObject(s.mode().name()), s);
        }
        ArrayNode results = root.putArray("results");
        for (RetrievalCaseResult r : report.gatedCases()) {
            result(results.addObject(), r);
        }
        return root;
    }

    private static void summary(ObjectNode node, RetrievalSummary s) {
        node.put("answerableCases", s.answerableCases());
        node.put("unanswerableCases", s.unanswerableCases());
        node.put("recallAt5", s.recallAt5());
        node.put("hitAt5", s.hitAt5());
        node.put("mrrAt10", s.mrrAt10());
        node.put("ndcgAt10", s.ndcgAt10());
        node.put("annRecallAt5", s.annRecallAt5());
        node.put("meanTopSimilarityAnswerable", s.meanTopSimilarityAnswerable());
        node.put("minTopSimilarityAnswerable", s.minTopSimilarityAnswerable());
        node.put("meanTopSimilarityUnanswerable", s.meanTopSimilarityUnanswerable());
        node.put("maxTopSimilarityUnanswerable", s.maxTopSimilarityUnanswerable());
    }

    private static void result(ObjectNode node, RetrievalCaseResult r) {
        node.put("id", r.caseId());
        node.put("kind", r.kind().name());
        node.put("mode", r.mode().name());
        r.applied().ifPresent(a -> node.put("rewritten", a));
        r.scores().ifPresent(s -> {
            node.put("recallAt5", s.recallAt5());
            node.put("hitAt5", s.hitAt5());
            node.put("reciprocalRank", s.reciprocalRank());
            node.put("ndcgAt10", s.ndcgAt10());
        });
        node.put("annRecallAt5", r.annRecallAt5());
        r.topSimilarity().ifPresent(v -> node.put("topSimilarity", v));
        ArrayNode top5 = node.putArray("top5");
        for (Passage p : r.top5()) {
            top5.add(String.format(Locale.ROOT, "%s %s #%d %.4f%s", p.accessionNo(), p.itemId(), p.ordinal(),
                    p.similarity(), p.relevant() ? " relevant" : ""));
        }
    }

    private void write(String name, String content) {
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve(name + ".tmp");
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot write " + dir.resolve(name), e);
        }
    }
}
