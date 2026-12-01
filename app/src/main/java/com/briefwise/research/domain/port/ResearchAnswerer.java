package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;

/** Outbound port: writes the claims of a research answer from the supplied sources only (ADR 0038). */
public interface ResearchAnswerer {

    /**
     * A provider error or invalid output is a {@link AnswererResult.Failed}, never an exception.
     *
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if a live call would exceed the
     *         daily budget (checked before the call; a replayed call is free and not gated)
     * @throws com.briefwise.shared.domain.exception.ReplayMissException in replay mode, for an unrecorded input
     */
    AnswererResult answer(AnswerRequest request);
}
