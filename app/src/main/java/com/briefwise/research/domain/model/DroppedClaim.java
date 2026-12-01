package com.briefwise.research.domain.model;

import java.util.Objects;

/**
 * A claim the validator removed, kept for audit and for the answer eval (share of claims dropped, by reason).
 * {@code detail} names what failed, e.g. the unknown id or the ungrounded number.
 */
public record DroppedClaim(ClaimDraft claim, Reason reason, String detail) {

    public enum Reason {
        /** The claim has no text. */
        EMPTY_TEXT,
        /** The claim cites no source. */
        NO_SOURCE,
        /** The claim cites an id that was not supplied (a fabricated citation). */
        UNKNOWN_SOURCE,
        /** The quote is shorter than {@link AnswerValidator#MIN_QUOTE_CHARS} characters, too short to prove anything. */
        QUOTE_TOO_SHORT,
        /** The quote is not in any of the cited sources. */
        QUOTE_NOT_FOUND,
        /** A number in the claim is in none of the cited sources. */
        UNGROUNDED_NUMBER
    }

    public DroppedClaim {
        Objects.requireNonNull(claim, "claim");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(detail, "detail");
    }
}
