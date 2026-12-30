package com.briefwise.risk.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * @param subject   ticker, or portfolio id
 * @param observed  the number that fired the rule
 * @param threshold what it was compared with
 */
public record RiskAlert(AlertType type, SubjectType subjectType, String subject, LocalDate asOf, double observed,
                        double threshold, String explanation) {

    public RiskAlert {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(subjectType, "subjectType");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(asOf, "asOf");
        Objects.requireNonNull(explanation, "explanation");
    }
}
