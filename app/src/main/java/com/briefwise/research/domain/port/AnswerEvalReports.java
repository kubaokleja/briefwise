package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.AnswerEvalBaseline;
import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalReport;
import com.briefwise.research.domain.model.JudgeCalibration;
import java.util.Optional;

/** Outbound port: the answer eval's files in {@code evals/results/research-answer/} (ADR 0040). */
public interface AnswerEvalReports {

    /** @throws IllegalStateException if {@code baseline.json} exists but cannot be read */
    Optional<AnswerEvalBaseline> baseline();

    /**
     * The committed calibration: human labels joined with the judge's verdicts on the same claims.
     *
     * @throws IllegalStateException if the calibration files exist but do not match (unknown key, bad label)
     */
    Optional<JudgeCalibration> calibration();

    /**
     * Writes {@code latest.json} (baseline-compatible), {@code latest.md} (summary, gate, cases) and the calibration
     * sheets of this run: the claims without verdicts (to label blind) and the judge's verdicts.
     */
    void write(AnswerEvalReport report, AnswerEvalGate.Result gate);
}
