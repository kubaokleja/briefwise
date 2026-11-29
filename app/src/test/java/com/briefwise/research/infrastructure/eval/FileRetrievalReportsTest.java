package com.briefwise.research.infrastructure.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.RagGoldenFingerprint;
import com.briefwise.research.domain.model.RetrievalCaseResult;
import com.briefwise.research.domain.model.RetrievalCaseResult.Mode;
import com.briefwise.research.domain.model.RetrievalCaseResult.Passage;
import com.briefwise.research.domain.model.RetrievalGate;
import com.briefwise.research.domain.model.RetrievalMetrics.Scores;
import com.briefwise.research.domain.model.RetrievalReport;
import com.briefwise.research.domain.model.SearchMode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** latest.json committed as baseline.json reads back as the same baseline; latest.md has the table and misses. */
class FileRetrievalReportsTest {

    @TempDir
    Path dir;

    @Test
    void latest_json_is_a_valid_baseline_and_the_markdown_lists_misses() throws IOException {
        FileRetrievalReports reports = new FileRetrievalReports(new ResearchEvalProperties("unused", dir.toString(),
                false));
        RetrievalReport report = report();
        RetrievalGate.Result gate = new RetrievalGate(false).check(report.asBaseline(), Optional.empty());

        assertThat(reports.baseline()).isEmpty();
        reports.write(report, gate);
        Files.copy(dir.resolve("latest.json"), dir.resolve("baseline.json"));

        assertThat(reports.baseline()).contains(report.asBaseline());   // full precision, no rounding
        String json = Files.readString(dir.resolve("latest.json"), StandardCharsets.UTF_8);
        String md = Files.readString(dir.resolve("latest.md"), StandardCharsets.UTF_8);
        assertThat(json + md).doesNotContain("\r");
        assertThat(json).contains("\"verdict\" : \"NO_BASELINE\"").contains("0000320193-26-000026 7 #2 0.7000 relevant");
        assertThat(json).contains("\"method\" : \"VECTOR\"").contains("\"comparison\"");
        assertThat(md).contains("| FILTERED (gated) | 1 | 0.500 |")
                .contains("| VECTOR (gated) | FILTERED | 0.500 |")
                .contains("### Misses (filtered): 1")
                .contains("- `aapl-01` recall@5 0.50: What pushed margins up?")
                .contains("  - 0000320193-26-000026 1A #0 (0.710)");
    }

    @Test
    void a_baseline_from_before_slice_5_has_no_method_and_was_a_vector_search() throws IOException {
        FileRetrievalReports reports = new FileRetrievalReports(new ResearchEvalProperties("unused", dir.toString(),
                false));
        RetrievalReport report = report();
        reports.write(report, new RetrievalGate(false).check(report.asBaseline(), Optional.empty()));
        String latest = Files.readString(dir.resolve("latest.json"), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("baseline.json"), latest.replace("\"method\" : \"VECTOR\",", ""),
                StandardCharsets.UTF_8);

        assertThat(reports.baseline()).hasValueSatisfying(b -> assertThat(b.method()).isEqualTo(SearchMode.VECTOR));
    }

    @Test
    void an_unreadable_baseline_is_an_error_not_a_missing_one() throws IOException {
        Files.writeString(dir.resolve("baseline.json"), "{\"model\": \"x\"}", StandardCharsets.UTF_8);
        FileRetrievalReports reports = new FileRetrievalReports(new ResearchEvalProperties("unused", dir.toString(),
                false));

        assertThatThrownBy(reports::baseline).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Invalid retrieval baseline");
    }

    private static RetrievalReport report() {
        List<Passage> top = List.of(new Passage("0000320193-26-000026", "1A", 0, 0.71, false),
                new Passage("0000320193-26-000026", "7", 2, 0.7, true));
        Scores half = new Scores(0.5, 1, 0.5, 0.3065735963827292);
        List<RetrievalCaseResult> cases = List.of(
                new RetrievalCaseResult("aapl-01", Kind.MULTI_TICKER, SearchMode.VECTOR, Mode.FILTERED, "What pushed margins up?",
                        Optional.of(half), 1, Optional.of(0.71), top),
                new RetrievalCaseResult("aapl-01", Kind.MULTI_TICKER, SearchMode.VECTOR, Mode.UNFILTERED, "What pushed margins up?",
                        Optional.of(half), 0.8, Optional.of(0.71), top),
                new RetrievalCaseResult("none-01", Kind.UNANSWERABLE, SearchMode.VECTOR, Mode.FILTERED, "Will it recover?",
                        Optional.empty(), 1, Optional.of(0.43), List.of()),
                new RetrievalCaseResult("none-01", Kind.UNANSWERABLE, SearchMode.VECTOR, Mode.UNFILTERED, "Will it recover?",
                        Optional.empty(), 1, Optional.empty(), List.of()));
        return RetrievalReport.of("nomic-embed-text:v1.5", "chunks-1/512-64-100", "replay", SearchMode.VECTOR,
                new RagGoldenFingerprint(2, "c".repeat(64)), Instant.parse("2026-11-28T12:00:00Z"), cases);
    }
}
