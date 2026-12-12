package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.AnswerEvalResult;

/** Inbound port: the end-to-end answer eval on the RAG golden set (ADR 0040). */
public interface AnswerEvals {

    /**
     * Answers every golden question in one batch, judges every kept claim in a second, scores, reports and gates.
     *
     * @throws IllegalStateException if nothing is ingested, an anchor matches no chunk, or a batch was refused
     *                               (budget, no Anthropic model) or did not end in time
     */
    AnswerEvalResult evaluate();
}
