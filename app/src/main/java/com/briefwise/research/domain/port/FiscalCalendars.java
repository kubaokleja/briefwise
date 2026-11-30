package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.FiscalCalendar;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Optional;

/** Outbound port: a company's fiscal calendar, from the period of its latest stored annual report (ADR 0037). */
public interface FiscalCalendars {

    /** Empty if no 10-K with a period of report is stored for the ticker. */
    Optional<FiscalCalendar> of(Ticker ticker);
}
