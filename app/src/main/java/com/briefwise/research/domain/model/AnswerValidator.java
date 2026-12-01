package com.briefwise.research.domain.model;

import com.briefwise.research.domain.model.DroppedClaim.Reason;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deterministic hallucination control for the research answer (ADR 0038, A3). Each claim the model wrote is checked
 * against the sources it was given; a claim that fails one check is dropped, the others are kept. No model judges
 * anything here: an unsupported claim cannot reach the RM, however fluent it is.
 *
 * <p>Checks, in order (the first failure is the reason): text present; at least one cited id; every cited id
 * supplied; quote at least {@link #MIN_QUOTE_CHARS} characters; quote found in one of the cited sources (after
 * {@link Grounding#normaliseQuote}); every number of the claim's text found in the cited sources (union).
 */
public final class AnswerValidator {

    /** A shorter quote ("revenue", "Apple") proves nothing about the claim. */
    public static final int MIN_QUOTE_CHARS = 12;

    /** The outcome: kept claims in the model's order, and the dropped ones with their reason. */
    public record Result(List<Claim> kept, List<DroppedClaim> dropped) {

        public Result {
            kept = List.copyOf(kept);
            dropped = List.copyOf(dropped);
        }

        public int total() {
            return kept.size() + dropped.size();
        }
    }

    private AnswerValidator() {
    }

    public static Result validate(List<ClaimDraft> drafts, ResearchSources sources) {
        List<Claim> kept = new ArrayList<>();
        List<DroppedClaim> dropped = new ArrayList<>();
        for (ClaimDraft draft : drafts) {
            Optional<DroppedClaim> failure = check(draft, sources);
            if (failure.isPresent()) {
                dropped.add(failure.get());
            } else {
                kept.add(new Claim(draft.text(), draft.sourceIds(), draft.quote()));
            }
        }
        return new Result(kept, dropped);
    }

    private static Optional<DroppedClaim> check(ClaimDraft draft, ResearchSources sources) {
        if (draft.text().isBlank()) {
            return drop(draft, Reason.EMPTY_TEXT, "");
        }
        if (draft.sourceIds().isEmpty()) {
            return drop(draft, Reason.NO_SOURCE, "");
        }
        List<String> unknown = draft.sourceIds().stream().filter(id -> sources.byId(id).isEmpty()).toList();
        if (!unknown.isEmpty()) {
            return drop(draft, Reason.UNKNOWN_SOURCE, String.join(", ", unknown));
        }
        List<ResearchSource> cited = draft.sourceIds().stream().map(id -> sources.byId(id).orElseThrow()).toList();
        String quote = Grounding.normaliseQuote(draft.quote());
        if (quote.length() < MIN_QUOTE_CHARS) {
            return drop(draft, Reason.QUOTE_TOO_SHORT, draft.quote());
        }
        if (cited.stream().noneMatch(s -> Grounding.normalise(s.text()).contains(quote))) {
            return drop(draft, Reason.QUOTE_NOT_FOUND, draft.quote());
        }
        Set<String> available = cited.stream().flatMap(s -> Grounding.numbers(s.text()).stream())
                .collect(Collectors.toSet());
        List<String> ungrounded = Grounding.numbers(draft.text()).stream().filter(n -> !available.contains(n))
                .toList();
        if (!ungrounded.isEmpty()) {
            return drop(draft, Reason.UNGROUNDED_NUMBER, String.join(", ", ungrounded));
        }
        return Optional.empty();
    }

    private static Optional<DroppedClaim> drop(ClaimDraft draft, Reason reason, String detail) {
        return Optional.of(new DroppedClaim(draft, reason, detail));
    }
}
