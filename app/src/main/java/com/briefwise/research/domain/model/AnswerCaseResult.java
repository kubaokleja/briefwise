package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.ResearchAnswer.Status;
import java.util.List;
import java.util.Objects;

/**
 * One golden case through the answer pipeline (ADR 0040).
 *
 * @param anchorRetrieved     a filing passage given to the answer contains an anchor of the case (always false for
 *                            unanswerable cases, which have none)
 * @param refusedByCompliance the kept claims broke a compliance rule (not the question gate)
 * @param fallback            the answer output was unusable (a flagged "I don't know")
 * @param anchorCited         a kept claim cites a passage that contains an anchor
 * @param claimsTotal         claims the model wrote, kept and dropped
 * @param kept                the kept claims with the judge's verdicts
 * @param dropped             why the validator removed the other claims
 */
public record AnswerCaseResult(String caseId, Kind kind, String question, boolean anchorRetrieved, Status status,
                               boolean refusedByCompliance, boolean fallback, boolean anchorCited, int claimsTotal,
                               List<JudgedClaim> kept, List<DroppedClaim.Reason> dropped) {

    public AnswerCaseResult {
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(status, "status");
        kept = List.copyOf(kept);
        dropped = List.copyOf(dropped);
        if (claimsTotal != kept.size() + dropped.size()) {
            throw new IllegalArgumentException(caseId + ": " + claimsTotal + " claims but " + kept.size() + " kept and "
                    + dropped.size() + " dropped");
        }
    }

    /** "I don't know", or a question the question gate refused; a compliance refusal of an answer is not one. */
    public boolean abstained() {
        return status == Status.NO_ANSWER || status == Status.REFUSED && !refusedByCompliance;
    }

    public boolean answerable() {
        return kind != Kind.UNANSWERABLE;
    }
}
