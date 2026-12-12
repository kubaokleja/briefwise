package com.briefwise.research.infrastructure.eval;

import com.briefwise.research.domain.model.AnswerEvalGate;
import com.briefwise.research.domain.model.AnswerEvalPolicy;
import com.briefwise.research.domain.model.RetrievalAsOf;
import com.briefwise.research.domain.model.RetrievalGate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The retrieval gate of ADR 0035 and the eval's rewrite date (ADR 0037) from {@code briefwise.research.eval.*}. */
@Configuration(proxyBeanMethods = false)
class ResearchEvalConfig {

    @Bean
    RetrievalGate retrievalGate(ResearchEvalProperties properties) {
        return new RetrievalGate(properties.acceptNewBaseline());
    }

    @Bean
    AnswerEvalPolicy answerEvalPolicy(AnswerEvalProperties p) {
        return new AnswerEvalPolicy(new AnswerEvalGate.Floors(p.minDontKnowAccuracy(), p.minAnsweredAnchorRetrieved(),
                p.minSupported(), p.maxUnsupported(), p.maxComplianceRefusals()), p.maxDropPoints(),
                p.acceptNewBaseline());
    }

    @Bean
    RetrievalAsOf retrievalAsOf(ResearchEvalProperties properties) {
        return new RetrievalAsOf(properties.asOf());
    }
}
