package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.AnswerCaseResult;
import com.briefwise.research.domain.model.AnswerEvalBaseline;
import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalMetrics;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.JudgeAgreement;
import com.briefwise.research.domain.model.JudgeCalibration;
import com.briefwise.research.domain.model.JudgeVerdict;
import com.briefwise.research.domain.model.JudgedClaim;
import com.briefwise.research.domain.model.RagGoldenFingerprint;
import com.briefwise.research.domain.model.Rate;
import com.briefwise.research.domain.port.AnswerEvalReports;
import com.briefwise.shared.infrastructure.csv.Rfc4180;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
 * The answer eval's files (ADR 0040), in {@code results-dir}:
 * <ul>
 *   <li>{@code latest.json} (baseline-compatible) and {@code latest.md}: written each run; {@code baseline.json} is a
 *       committed copy of a chosen {@code latest.json}, never written here;</li>
 *   <li>{@code latest-claims.csv}: every kept claim with its cited passages and an empty {@code label} column, to label
 *       blind (without the judge's verdict); {@code latest-judge.csv}: the judge's verdicts on the same keys;</li>
 *   <li>{@code calibration/labels.csv} (a labelled claims sheet) and {@code calibration/judge.csv} (the judge file of
 *       the same run): committed by hand; joined on {@code key} for the agreement.</li>
 * </ul>
 * Filing text is public (SEC EDGAR); the eval database holds no news, so no news text reaches these files.
 */
@Component
class FileAnswerEvalReports implements AnswerEvalReports {

    static final String LATEST_JSON = "latest.json";
    static final String LATEST_MD = "latest.md";
    static final String BASELINE_JSON = "baseline.json";
    static final String CLAIMS_CSV = "latest-claims.csv";
    static final String JUDGE_CSV = "latest-judge.csv";
    static final String CALIBRATION_LABELS = "calibration/labels.csv";
    static final String CALIBRATION_JUDGE = "calibration/judge.csv";

    static final List<String> CLAIM_COLUMNS = List.of("key", "case", "question", "claim", "quote", "cited", "label");
    static final List<String> JUDGE_COLUMNS = List.of("key", "judgePrompt", "verdict", "reason");

    private final Path dir;
    private final JsonMapper json = JsonMapper.builder().build();
    private final ObjectWriter writer;

    FileAnswerEvalReports(AnswerEvalProperties properties) {
        this.dir = Path.of(properties.resultsDir());
        DefaultIndenter lf = new DefaultIndenter("  ", "\n");
        this.writer = json.writer().with(new DefaultPrettyPrinter().withObjectIndenter(lf).withArrayIndenter(lf));
    }

    @Override
    public Optional<AnswerEvalBaseline> baseline() {
        Path file = dir.resolve(BASELINE_JSON);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            JsonNode run = json.readTree(Files.readString(file, StandardCharsets.UTF_8)).required("run");
            return Optional.of(new AnswerEvalBaseline(
                    new RagGoldenFingerprint(run.required("cases").asInt(), run.required("goldenSha256").asString()),
                    run.required("corpus").asString(), run.required("judgeModel").asString(),
                    run.required("judgePromptVersion").asString(), run.required("answerModel").asString(),
                    run.required("answerPromptVersion").asString(), run.required("searchMode").asString(),
                    run.required("answeredAnchorRetrieved").asDouble(), run.required("supported").asDouble()));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        } catch (JacksonException | IllegalArgumentException e) {
            throw new IllegalStateException("Invalid answer eval baseline " + file + ": " + e.getMessage(), e);
        }
    }

    @Override
    public Optional<JudgeCalibration> calibration() {
        Path labelsFile = dir.resolve(CALIBRATION_LABELS);
        Path judgeFile = dir.resolve(CALIBRATION_JUDGE);
        if (!Files.exists(labelsFile) || !Files.exists(judgeFile)) {
            return Optional.empty();
        }
        Map<String, JudgeVerdict> labels = column(labelsFile, "label");
        Map<String, JudgeVerdict> judge = column(judgeFile, "verdict");
        Set<String> versions = new HashSet<>(read(judgeFile, "judgePrompt").values());
        if (versions.size() != 1) {
            throw new IllegalStateException(judgeFile + " must hold the verdicts of one judge prompt version, has "
                    + versions);
        }
        List<JudgeAgreement.Pair> pairs = new ArrayList<>();
        labels.forEach((key, human) -> {
            JudgeVerdict judged = judge.get(key);
            if (judged == null) {
                throw new IllegalStateException("Labelled claim " + key + " has no judge verdict in " + judgeFile);
            }
            pairs.add(new JudgeAgreement.Pair(human, judged));
        });
        if (pairs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new JudgeCalibration(versions.iterator().next(), JudgeAgreement.of(pairs)));
    }

    /** The non-empty verdicts of one column, by key. */
    private static Map<String, JudgeVerdict> column(Path file, String column) {
        Map<String, JudgeVerdict> verdicts = new HashMap<>();
        read(file, column).forEach((key, value) -> {
            if (!value.isBlank()) {
                try {
                    verdicts.put(key, JudgeVerdict.valueOf(value.strip().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException e) {
                    throw new IllegalStateException(file + ": " + key + " has an unknown verdict '" + value
                            + "' (SUPPORTED, PARTIAL, UNSUPPORTED)");
                }
            }
        });
        return verdicts;
    }

    private static Map<String, String> read(Path file, String column) {
        List<List<String>> rows;
        try {
            rows = Rfc4180.parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        if (rows.isEmpty()) {
            return Map.of();
        }
        List<String> header = rows.getFirst().stream().map(h -> h.strip().replace("\uFEFF", "")).toList();
        int key = header.indexOf("key");
        int value = header.indexOf(column);
        if (key < 0 || value < 0) {
            throw new IllegalStateException(file + " needs the columns key and " + column + ", has " + header);
        }
        Map<String, String> values = new HashMap<>();
        for (List<String> row : rows.subList(1, rows.size())) {
            if (row.size() > Math.max(key, value) && !row.get(key).isBlank()) {
                values.put(row.get(key).strip(), row.get(value));
            }
        }
        return values;
    }

    @Override
    public void write(AnswerEvalReport report, AnswerEvalGate.Result gate) {
        write(LATEST_JSON, writer.writeValueAsString(toJson(report, gate)) + "\n");
        write(LATEST_MD, AnswerEvalMarkdown.render(report, gate));
        StringBuilder claims = new StringBuilder(Rfc4180.line(CLAIM_COLUMNS));
        StringBuilder verdicts = new StringBuilder(Rfc4180.line(JUDGE_COLUMNS));
        for (AnswerCaseResult c : report.cases()) {
            for (JudgedClaim claim : c.kept()) {
                claims.append(Rfc4180.line(List.of(claim.key(), c.caseId(), c.question(), claim.text(),
                        claim.quote(), claim.cited(), "")));
                verdicts.append(Rfc4180.line(List.of(claim.key(), report.run().judgePromptVersion(),
                        claim.judgement().map(j -> j.verdict().name()).orElse(""),
                        claim.judgement().map(JudgedClaim.Judgement::reason).orElse(""))));
            }
        }
        write(CLAIMS_CSV, claims.toString());
        write(JUDGE_CSV, verdicts.toString());
    }

    private ObjectNode toJson(AnswerEvalReport report, AnswerEvalGate.Result gate) {
        ObjectNode root = json.createObjectNode();
        AnswerEvalBaseline r = report.run();
        ObjectNode run = root.putObject("run");
        run.put("cases", r.golden().cases());
        run.put("goldenSha256", r.golden().sha256());
        run.put("corpus", r.corpus());
        run.put("judgeModel", r.judgeModel());
        run.put("judgePromptVersion", r.judgePromptVersion());
        run.put("answerModel", r.answerModel());
        run.put("answerPromptVersion", r.answerPromptVersion());
        run.put("searchMode", r.searchMode());
        run.put("answeredAnchorRetrieved", r.answeredAnchorRetrieved());
        run.put("supported", r.supported());
        root.put("ranAt", report.createdAt().toString());
        ObjectNode verdict = root.putObject("gate");
        verdict.put("verdict", gate.verdict().name());
        verdict.put("judgeGated", report.judgeGated());
        verdict.put("message", gate.message());
        gate.failures().forEach(verdict.putArray("failures")::add);
        gate.notes().forEach(verdict.putArray("notes")::add);
        report.calibration().ifPresent(c -> {
            ObjectNode cal = root.putObject("calibration");
            cal.put("judgePromptVersion", c.judgePromptVersion());
            cal.put("pairs", c.agreement().pairs());
            cal.put("percentAgreement", c.agreement().percentAgreement());
            cal.put("kappa", c.agreement().kappa());
        });
        ObjectNode cost = root.putObject("cost");
        cost.put("answerBatchId", report.answerBatchId());
        cost.put("answerUsd", report.answerCostUsd());
        cost.put("judgeBatchId", report.judgeBatchId());
        cost.put("judgeUsd", report.judgeCostUsd());
        metrics(root.putObject("metrics"), report.metrics());
        ArrayNode cases = root.putArray("results");
        for (AnswerCaseResult c : report.cases()) {
            ObjectNode node = cases.addObject();
            node.put("id", c.caseId());
            node.put("kind", c.kind().name());
            node.put("status", c.status().name());
            node.put("anchorRetrieved", c.anchorRetrieved());
            node.put("anchorCited", c.anchorCited());
            node.put("refusedByCompliance", c.refusedByCompliance());
            node.put("fallback", c.fallback());
            node.put("claims", c.claimsTotal());
            c.dropped().forEach(d -> node.withArray("dropped").add(d.name()));
            c.kept().forEach(k -> node.withArray("verdicts")
                    .add(k.judgement().map(j -> j.verdict().name()).orElse("NONE")));
        }
        return root;
    }

    private static void metrics(ObjectNode node, AnswerEvalMetrics m) {
        node.put("cases", m.cases());
        rate(node, "dontKnowAccuracy", m.dontKnowAccuracy());
        rate(node, "answeredAnchorRetrieved", m.answeredAnchorRetrieved());
        rate(node, "answeredAll", m.answeredAll());
        rate(node, "supported", m.supported());
        rate(node, "partial", m.partial());
        rate(node, "unsupported", m.unsupported());
        rate(node, "unjudged", m.unjudged());
        node.put("complianceRefusals", m.complianceRefusals());
        node.put("fallbacks", m.fallbacks());
        rate(node, "claimsKept", m.claimsKept());
        rate(node, "anchorCited", m.anchorCited());
        ObjectNode reasons = node.putObject("dropReasons");
        m.dropReasons().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .forEach(e -> reasons.put(e.getKey().name(), e.getValue()));
    }

    private static void rate(ObjectNode node, String name, Rate rate) {
        ObjectNode r = node.putObject(name);
        r.put("hits", rate.hits());
        r.put("total", rate.total());
        rate.value().ifPresent(v -> r.put("value", v));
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
