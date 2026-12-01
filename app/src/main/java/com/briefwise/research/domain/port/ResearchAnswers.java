package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.ResearchAnswer;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Optional;
import java.util.UUID;

/** Inbound port: cited answers to an RM's research question (ADR 0038). Implemented by a package-private service. */
public interface ResearchAnswers {

    /**
     * Answers and stores one question.
     *
     * @param ticker the company asked about, if the RM named one; otherwise the query rewriter's company names
     * @throws IllegalArgumentException if the question is blank or longer than 1,000 characters
     * @throws com.briefwise.shared.domain.exception.UsageLimitExceededException if a budget (query embedding or the
     *         answer) is used up; nothing is stored
     * @throws com.briefwise.shared.domain.exception.ReplayMissException in replay mode, for an unrecorded input
     * @throws com.briefwise.shared.domain.exception.FeatureUnavailableException if no chat model is configured
     */
    ResearchAnswer ask(String question, Optional<Ticker> ticker);

    /** @throws com.briefwise.research.domain.model.ResearchAnswerNotFoundException if no answer has this id */
    ResearchAnswer get(UUID id);
}
