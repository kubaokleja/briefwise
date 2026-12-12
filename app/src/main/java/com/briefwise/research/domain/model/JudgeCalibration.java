package com.briefwise.research.domain.model;

import java.util.Objects;

/**
 * The committed calibration of the judge (ADR 0040): human labels against the judge's verdicts on one sheet of
 * claims, for one judge prompt version. It gates only while that version is the current one.
 */
public record JudgeCalibration(String judgePromptVersion, JudgeAgreement agreement) {

    public JudgeCalibration {
        Objects.requireNonNull(judgePromptVersion, "judgePromptVersion");
        Objects.requireNonNull(agreement, "agreement");
    }

    /** The judge floors gate only for a calibrated judge of the version in use. */
    public boolean gates(String currentJudgePromptVersion) {
        return judgePromptVersion.equals(currentJudgePromptVersion) && agreement.calibrated();
    }
}
