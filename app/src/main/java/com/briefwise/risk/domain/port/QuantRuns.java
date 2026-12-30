package com.briefwise.risk.domain.port;

import java.time.LocalDate;
import java.util.Optional;

/** The batch's run log ({@code quant_runs}). */
public interface QuantRuns {

    /** The newest day a successful batch forecast from. */
    Optional<LocalDate> latestSuccessfulAsOf();
}
