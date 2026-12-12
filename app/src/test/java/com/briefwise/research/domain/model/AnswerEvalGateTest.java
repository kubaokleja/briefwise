package com.briefwise.research.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.domain.model.AnswerEvalGate.Floors;
import com.briefwise.research.domain.model.AnswerEvalGate.Result;
import com.briefwise.research.domain.model.AnswerEvalGate.Verdict;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AnswerEvalGateTest {

    private static final Floors FLOORS = new Floors(0.85, 0.80, 0.90, 0.05, 0);
    private static final RagGoldenFingerprint GOLDEN = new RagGoldenFingerprint(45, "a".repeat(64));
    private static final AnswerEvalGate CALIBRATED = new AnswerEvalGate(FLOORS, 5.0, true, false);
    private static final AnswerEvalGate UNCALIBRATED = new AnswerEvalGate(FLOORS, 5.0, false, false);

    @Test
    void floors_met_without_a_baseline_pass_and_say_so() {
        Result r = CALIBRATED.check(run(0.85, 0.93), metrics(6, 7, 26, 30, 28, 30, 1, 0), Optional.empty());

        assertThat(r.verdict()).isEqualTo(Verdict.NO_BASELINE);
        assertThat(r.verdict().passed()).isTrue();
        assertThat(r.failures()).isEmpty();
    }

    @Test
    void each_missed_floor_fails_the_run() {
        Result r = CALIBRATED.check(run(0.7, 0.8), metrics(5, 7, 21, 30, 24, 30, 3, 1), Optional.empty());

        assertThat(r.verdict()).isEqualTo(Verdict.FAILED);
        assertThat(r.failures()).hasSize(5).anySatisfy(f -> assertThat(f).startsWith("\"I don't know\" accuracy"))
                .anySatisfy(f -> assertThat(f).startsWith("answered rate (anchor retrieved)"))
                .anySatisfy(f -> assertThat(f).startsWith("judge SUPPORTED"))
                .anySatisfy(f -> assertThat(f).startsWith("judge UNSUPPORTED 0.100"))
                .anySatisfy(f -> assertThat(f).startsWith("compliance refusals 1 > 0"));
    }

    @Test
    void before_calibration_the_judge_floors_are_reported_not_gated() {
        Result r = UNCALIBRATED.check(run(0.85, 0.8), metrics(6, 7, 26, 30, 24, 30, 3, 0), Optional.empty());

        assertThat(r.verdict()).isEqualTo(Verdict.NO_BASELINE);
        assertThat(r.notes()).anySatisfy(n -> assertThat(n).startsWith("judge SUPPORTED").endsWith("not calibrated)"));
    }

    @Test
    void a_gated_metric_that_was_not_measured_fails() {
        Result r = CALIBRATED.check(run(0, 0), metrics(6, 7, 0, 0, 0, 0, 0, 0), Optional.empty());

        assertThat(r.verdict()).isEqualTo(Verdict.FAILED);
        assertThat(r.failures()).anySatisfy(f -> assertThat(f).contains("not measured"));
    }

    @Test
    void a_drop_of_more_than_five_points_regresses_and_five_exactly_passes() {
        AnswerEvalBaseline base = run(0.90, 0.95);

        Result exactly = CALIBRATED.check(run(0.85, 0.95), metrics(6, 7, 17, 20, 19, 20, 0, 0), Optional.of(base));
        Result more = CALIBRATED.check(run(0.849, 0.95), metrics(6, 7, 17, 20, 19, 20, 0, 0), Optional.of(base));

        assertThat(exactly.verdict()).isEqualTo(Verdict.PASSED);
        assertThat(more.verdict()).isEqualTo(Verdict.REGRESSED);
        assertThat(more.failures()).singleElement().asString().contains("more than the allowed drop");
    }

    @Test
    void another_judge_or_corpus_is_not_comparable_unless_accepted_but_another_answer_prompt_is_measured() {
        AnswerEvalBaseline base = run(0.90, 0.95);
        AnswerEvalBaseline otherJudge = new AnswerEvalBaseline(GOLDEN, "corpus", "judge", "v2", "haiku", "v1",
                "VECTOR", 0.90, 0.95);
        AnswerEvalBaseline otherPrompt = new AnswerEvalBaseline(GOLDEN, "corpus", "judge", "v1", "haiku", "v2",
                "VECTOR", 0.90, 0.95);
        AnswerEvalMetrics ok = metrics(6, 7, 18, 20, 19, 20, 0, 0);

        assertThat(CALIBRATED.check(otherJudge, ok, Optional.of(base)).verdict()).isEqualTo(Verdict.NOT_COMPARABLE);
        assertThat(new AnswerEvalGate(FLOORS, 5.0, true, true).check(otherJudge, ok, Optional.of(base)).verdict())
                .isEqualTo(Verdict.BASELINE_ACCEPTED);
        Result measured = CALIBRATED.check(otherPrompt, ok, Optional.of(base));
        assertThat(measured.verdict()).isEqualTo(Verdict.PASSED);
        assertThat(measured.notes()).contains("measured change: answer prompt v2 vs v1");
    }

    private static AnswerEvalBaseline run(double answered, double supported) {
        return new AnswerEvalBaseline(GOLDEN, "corpus", "judge", "v1", "haiku", "v1", "VECTOR", answered, supported);
    }

    private static AnswerEvalMetrics metrics(int dontKnow, int unanswerable, int answered, int retrieved,
                                             int supported, int kept, int unsupported, int refusals) {
        return new AnswerEvalMetrics(45, new Rate(dontKnow, unanswerable), new Rate(answered, retrieved),
                new Rate(answered, retrieved), new Rate(supported, kept), new Rate(0, kept),
                new Rate(unsupported, kept), new Rate(0, kept), refusals, 0, new Rate(kept, kept), Map.of(),
                new Rate(0, 0));
    }
}
