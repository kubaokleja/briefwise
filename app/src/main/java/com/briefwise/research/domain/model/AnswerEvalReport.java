package com.briefwise.research.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One answer eval run (ADR 0040): what was measured ({@code run}, also the baseline candidate), the metrics, every
 * case, the cost of both batches and the judge calibration in force.
 *
 * @param judgeGated whether the judge floors gated this run (a calibration of the current judge with kappa >= 0.6)
 */
public record AnswerEvalReport(AnswerEvalBaseline run, AnswerEvalMetrics metrics, List<AnswerCaseResult> cases,
                               String answerBatchId, BigDecimal answerCostUsd, String judgeBatchId,
                               BigDecimal judgeCostUsd, Optional<JudgeCalibration> calibration, boolean judgeGated,
                               Instant createdAt) {

    public AnswerEvalReport {
        Objects.requireNonNull(run, "run");
        Objects.requireNonNull(metrics, "metrics");
        cases = List.copyOf(cases);
        Objects.requireNonNull(answerBatchId, "answerBatchId");
        Objects.requireNonNull(answerCostUsd, "answerCostUsd");
        Objects.requireNonNull(judgeBatchId, "judgeBatchId");
        Objects.requireNonNull(judgeCostUsd, "judgeCostUsd");
        Objects.requireNonNull(calibration, "calibration");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public BigDecimal costUsd() {
        return answerCostUsd.add(judgeCostUsd);
    }
}
