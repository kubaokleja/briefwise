package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.port.ResearchAnswerer;
import com.briefwise.shared.domain.exception.FeatureUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Active when no chat model is configured: never calls an LLM, so no answer is made or stored. No cost. */
@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none", matchIfMissing = true)
class NoChatModelResearchAnswerer implements ResearchAnswerer {

    /** The feature name of the answer (ADR 0038); a 503 names it. */
    static final String FEATURE = "research-answer";

    private static final Logger log = LoggerFactory.getLogger(NoChatModelResearchAnswerer.class);

    @Override
    public AnswererResult answer(AnswerRequest request) {
        log.debug("No chat model configured; no answer for {}", request.answerId());
        return new AnswererResult.Deferred("no chat model configured");
    }

    @Override
    public void ensureAvailable() {
        throw new FeatureUnavailableException(FEATURE, "no chat model configured");
    }
}
