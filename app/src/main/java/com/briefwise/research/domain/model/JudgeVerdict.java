package com.briefwise.research.domain.model;

/**
 * The faithfulness verdict on one kept claim (ADR 0040), from the LLM judge or a human calibration label: does the
 * cited text support what the claim says?
 */
public enum JudgeVerdict {
    /** Everything the claim states is said in the cited passages or follows directly from them. */
    SUPPORTED,
    /** The core is supported, but the claim adds or drops something that changes its meaning. */
    PARTIAL,
    /** The passages do not state the claim, contradict it, or the claim misreads them. */
    UNSUPPORTED
}
