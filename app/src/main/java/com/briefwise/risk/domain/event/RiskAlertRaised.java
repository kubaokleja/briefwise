package com.briefwise.risk.domain.event;

import com.briefwise.risk.domain.model.AlertType;
import com.briefwise.risk.domain.model.SubjectType;
import java.time.Instant;

/** Published in process only; no consumer outside the application needs it yet (ADR 0011, 0048). */
public record RiskAlertRaised(AlertType type, SubjectType subjectType, String subject, Instant occurredAt) {
}
