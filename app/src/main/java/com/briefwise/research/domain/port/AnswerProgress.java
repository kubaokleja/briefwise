package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.AnswerStep;
import java.util.UUID;

/**
 * Listener for the progress of one research answer (ADR 0039), e.g. the SSE stream. Called on the thread that builds
 * the answer. An implementation must not throw: a client that went away does not stop the answer, which is still
 * stored.
 */
public interface AnswerProgress {

    /** For callers that do not follow progress (the plain {@code POST}). */
    AnswerProgress NONE = new AnswerProgress() {
        @Override
        public void started(UUID answerId) {
        }

        @Override
        public void step(AnswerStep step) {
        }
    };

    /** First call: the id the answer will be stored under. */
    void started(UUID answerId);

    void step(AnswerStep step);
}
