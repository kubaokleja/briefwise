package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.ResearchAnswer.Status;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The answer eval metrics of ADR 0040, computed from the case results. Pure and deterministic for given results.
 *
 * @param dontKnowAccuracy          unanswerable cases that abstain: {@code NO_ANSWER}, or refused by the question gate
 *                                  (a forecast or advice question; no model call)
 * @param answeredAnchorRetrieved   answerable cases with an anchor among the passages that end {@code ANSWERED}
 * @param answeredAll               answerable cases that end {@code ANSWERED}
 * @param supported                 kept claims judged {@code SUPPORTED} (of all kept claims)
 * @param partial                   kept claims judged {@code PARTIAL}
 * @param unsupported               kept claims judged {@code UNSUPPORTED}
 * @param unjudged                  kept claims without a usable judge verdict
 * @param complianceRefusals        cases whose answer was refused by the answer compliance check
 * @param fallbacks                 cases whose answer output was unusable
 * @param claimsKept                kept claims of all claims the model wrote
 * @param dropReasons               dropped claims by reason
 * @param anchorCited               answered answerable cases in which a kept claim cites an anchor passage
 */
public record AnswerEvalMetrics(int cases, Rate dontKnowAccuracy, Rate answeredAnchorRetrieved, Rate answeredAll,
                                Rate supported, Rate partial, Rate unsupported, Rate unjudged, int complianceRefusals,
                                int fallbacks, Rate claimsKept, Map<DroppedClaim.Reason, Integer> dropReasons,
                                Rate anchorCited) {

    public AnswerEvalMetrics {
        dropReasons = Map.copyOf(dropReasons);
    }

    public static AnswerEvalMetrics of(List<AnswerCaseResult> results) {
        List<AnswerCaseResult> answerable = results.stream().filter(AnswerCaseResult::answerable).toList();
        List<AnswerCaseResult> unanswerable = results.stream().filter(r -> !r.answerable()).toList();
        List<AnswerCaseResult> retrieved = answerable.stream().filter(AnswerCaseResult::anchorRetrieved).toList();
        List<AnswerCaseResult> answered = answerable.stream().filter(r -> r.status() == Status.ANSWERED).toList();
        List<JudgedClaim> kept = results.stream().flatMap(r -> r.kept().stream()).toList();

        Map<DroppedClaim.Reason, Integer> reasons = new EnumMap<>(DroppedClaim.Reason.class);
        results.forEach(r -> r.dropped().forEach(reason -> reasons.merge(reason, 1, Integer::sum)));
        int written = results.stream().mapToInt(AnswerCaseResult::claimsTotal).sum();

        return new AnswerEvalMetrics(results.size(),
                count(unanswerable, AnswerCaseResult::abstained),
                count(retrieved, r -> r.status() == Status.ANSWERED),
                count(answerable, r -> r.status() == Status.ANSWERED),
                count(kept, c -> c.is(JudgeVerdict.SUPPORTED)),
                count(kept, c -> c.is(JudgeVerdict.PARTIAL)),
                count(kept, c -> c.is(JudgeVerdict.UNSUPPORTED)),
                count(kept, c -> c.judgement().isEmpty()),
                (int) results.stream().filter(AnswerCaseResult::refusedByCompliance).count(),
                (int) results.stream().filter(AnswerCaseResult::fallback).count(),
                new Rate(kept.size(), written),
                reasons,
                count(answered, AnswerCaseResult::anchorCited));
    }

    private static <T> Rate count(List<T> items, Predicate<T> hit) {
        return new Rate((int) items.stream().filter(hit).count(), items.size());
    }
}
