package com.briefwise.research.infrastructure.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.briefwise.research.domain.model.AnswerCaseResult;
import com.briefwise.research.domain.model.AnswerEvalBaseline;
import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalMetrics;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.JudgeCalibration;
import com.briefwise.research.domain.model.JudgeVerdict;
import com.briefwise.research.domain.model.JudgedClaim;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.RagGoldenFingerprint;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import com.briefwise.shared.infrastructure.csv.Rfc4180;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileAnswerEvalReportsTest {

    @TempDir
    Path dir;

    private FileAnswerEvalReports reports() {
        return new FileAnswerEvalReports(new AnswerEvalProperties(dir.toString(), 0.85, 0.80, 0.90, 0.05, 0, 5.0,
                false));
    }

    @Test
    void latest_json_copied_to_baseline_json_reads_back_as_the_run() throws Exception {
        AnswerEvalReport report = report();
        reports().write(report, gate(report));

        assertThat(reports().baseline()).isEmpty();
        Files.copy(dir.resolve("latest.json"), dir.resolve("baseline.json"));
        assertThat(reports().baseline()).contains(report.run());
        // the fixture has no unanswerable case: the gate says so ("not measured"), the cases still render
        assertThat(Files.readString(dir.resolve("latest.md"))).contains("FAILED", "not measured", "a1", "PARTIAL");
    }

    @Test
    void the_claims_sheet_has_no_verdicts_and_the_judge_file_has_them_under_the_same_keys() throws Exception {
        reports().write(report(), gate(report()));

        List<List<String>> claims = Rfc4180.parse(Files.readString(dir.resolve("latest-claims.csv")));
        List<List<String>> judge = Rfc4180.parse(Files.readString(dir.resolve("latest-judge.csv")));

        assertThat(claims.getFirst()).isEqualTo(FileAnswerEvalReports.CLAIM_COLUMNS);
        assertThat(claims.subList(1, claims.size())).extracting(r -> r.getFirst()).containsExactly("a1#0", "a1#1");
        assertThat(String.join(" ", claims.get(1))).doesNotContain("SUPPORTED", "PARTIAL");
        assertThat(claims.get(1).get(5)).isEqualTo("F1: Margin rose, mainly on mix.");   // commas survive quoting
        assertThat(judge.subList(1, judge.size())).extracting(r -> r.get(0) + " " + r.get(2))
                .containsExactly("a1#0 SUPPORTED", "a1#1 PARTIAL");
    }

    @Test
    void labelled_claims_joined_with_the_judge_give_the_agreement_of_that_judge_version() throws Exception {
        reports().write(report(), gate(report()));
        Files.createDirectories(dir.resolve("calibration"));
        Files.copy(dir.resolve("latest-judge.csv"), dir.resolve("calibration/judge.csv"));
        String labelled = Files.readString(dir.resolve("latest-claims.csv"))
                .replaceFirst("mainly on mix\\.\",\n", "mainly on mix.\",supported\n");   // a1#0 only
        Files.writeString(dir.resolve("calibration/labels.csv"), "\uFEFF" + labelled, StandardCharsets.UTF_8);

        Optional<JudgeCalibration> calibration = reports().calibration();

        assertThat(calibration).hasValueSatisfying(c -> {   // only a1#0 is labelled: one pair, agreed
            assertThat(c.judgePromptVersion()).isEqualTo("judge-v1");
            assertThat(c.agreement().pairs()).isEqualTo(1);
            assertThat(c.agreement().percentAgreement()).isCloseTo(1.0, within(1e-9));
        });
    }

    @Test
    void a_bad_label_or_a_label_without_a_judge_verdict_is_an_error_and_no_files_is_no_calibration()
            throws Exception {
        assertThat(reports().calibration()).isEmpty();
        Files.createDirectories(dir.resolve("calibration"));
        Files.writeString(dir.resolve("calibration/judge.csv"), "key,judgePrompt,verdict,reason\na1#0,judge-v1,"
                + "SUPPORTED,ok\n");

        Files.writeString(dir.resolve("calibration/labels.csv"), "key,label\na1#0,maybe\n");
        assertThatThrownBy(() -> reports().calibration()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("unknown verdict 'maybe'");

        Files.writeString(dir.resolve("calibration/labels.csv"), "key,label\nz9#0,SUPPORTED\n");
        assertThatThrownBy(() -> reports().calibration()).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("z9#0 has no judge verdict");
    }

    private static AnswerEvalReport report() {
        JudgedClaim supported = new JudgedClaim("a1#0", "Margin rose on mix.", List.of("F1"), "Margin rose",
                "F1: Margin rose, mainly on mix.", Optional.of(new Judgement(JudgeVerdict.SUPPORTED, "Stated.")));
        JudgedClaim partial = new JudgedClaim("a1#1", "Margin rose sharply.", List.of("F1"), "Margin rose",
                "F1: Margin rose, mainly on mix.", Optional.of(new Judgement(JudgeVerdict.PARTIAL, "\"Sharply\" "
                + "is not stated.")));
        List<AnswerCaseResult> cases = List.of(new AnswerCaseResult("a1", Kind.ANSWERABLE, "Why, then?", true,
                Status.ANSWERED, false, false, true, 2, List.of(supported, partial), List.of()));
        AnswerEvalBaseline run = new AnswerEvalBaseline(new RagGoldenFingerprint(1, "b".repeat(64)),
                "2026-11-15/chunker-v2/nomic", "claude-sonnet-5-5", "judge-v1", "claude-haiku-5-5", "v1", "VECTOR",
                1.0, 0.5);
        return new AnswerEvalReport(run, AnswerEvalMetrics.of(cases), cases, "batch-a", new BigDecimal("0.01"),
                "batch-j", new BigDecimal("0.2"), Optional.empty(), false, Instant.parse("2026-12-12T10:00:00Z"));
    }

    private static AnswerEvalGate.Result gate(AnswerEvalReport report) {
        return new AnswerEvalGate(new AnswerEvalGate.Floors(0.85, 0.80, 0.90, 0.05, 0), 5.0, false, false)
                .check(report.run(), report.metrics(), Optional.empty());
    }
}
