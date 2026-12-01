package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.Claim;
import java.util.List;
import java.util.Optional;

/** Outbound port: the compliance rules on a research question and its answer (ADR 0038, A4). */
public interface AnswerCompliance {

    /** The rule a question breaks (it asks for a forecast or advice), checked before any LLM call; empty if none. */
    Optional<String> checkQuestion(String question);

    /**
     * The first rule the kept claims break (recommendation, forecast, a claim without citation); empty if none. The
     * disclaimer rule does not apply: the answer is internal to the RM.
     */
    Optional<String> checkAnswer(List<Claim> claims);
}
