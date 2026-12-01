package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.port.ResearchAnswerer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Active when no chat model is configured: never calls an LLM, so no answer is made or stored. No cost. */
@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "none", matchIfMissing = true)
class NoChatModelResearchAnswerer implements ResearchAnswerer {

    private static final Logger log = LoggerFactory.getLogger(NoChatModelResearchAnswerer.class);

    @Override
    public AnswererResult answer(AnswerRequest request) {
        log.debug("No chat model configured; no answer for {}", request.answerId());
        return new AnswererResult.Deferred("no chat model configured");
    }
}
