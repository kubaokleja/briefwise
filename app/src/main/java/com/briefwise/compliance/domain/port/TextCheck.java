package com.briefwise.compliance.domain.port;

import com.briefwise.compliance.domain.model.ComplianceResult;
import com.briefwise.compliance.domain.model.Passage;
import com.briefwise.compliance.domain.model.QuestionRules.Refusal;
import java.util.List;
import java.util.Optional;

/** Inbound port: check a generated text against the compliance rules. Implemented by a package-private service. */
public interface TextCheck {

    /**
     * @param passages the factual passages with their citation counts
     * @param fullText the whole text as shown, including the disclaimer
     */
    ComplianceResult check(List<Passage> passages, String fullText);

    /** Why an RM question must be refused before any LLM call (forecast or advice); empty if it may be answered. */
    Optional<Refusal> checkQuestion(String question);

    /** The fixed disclaimer every text must contain. */
    String disclaimer();
}
