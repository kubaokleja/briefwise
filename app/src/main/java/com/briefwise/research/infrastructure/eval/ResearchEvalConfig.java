package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.RetrievalGate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The retrieval gate of ADR 0035 from {@code briefwise.research.eval.accept-new-baseline}. */
@Configuration(proxyBeanMethods = false)
class ResearchEvalConfig {

    @Bean
    RetrievalGate retrievalGate(ResearchEvalProperties properties) {
        return new RetrievalGate(properties.acceptNewBaseline());
    }
}
