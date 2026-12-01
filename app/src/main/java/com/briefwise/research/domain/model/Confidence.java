package com.briefwise.research.domain.model;

/**
 * How much the RM can lean on an answer, derived in code by {@link ConfidencePolicy} (ADR 0038, A3), never reported
 * by the model.
 */
public enum Confidence {
    LOW,
    MEDIUM,
    HIGH
}
