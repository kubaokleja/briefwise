package com.briefwise.research.infrastructure.persistence;

import com.briefwise.research.domain.model.FiscalCalendar;
import com.briefwise.research.domain.port.FiscalCalendars;
import com.briefwise.shared.domain.model.Ticker;
import java.sql.Date;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The fiscal year-end month from the period of report of the ticker's latest stored 10-K (ADR 0037), served by
 * {@code research_filings_ticker_idx}. One small query per ticker and search: no cache, so a newly ingested 10-K
 * counts at once.
 */
@Component
class JdbcFiscalCalendars implements FiscalCalendars {

    private final JdbcTemplate jdbc;

    JdbcFiscalCalendars(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<FiscalCalendar> of(Ticker ticker) {
        return jdbc.query("""
                        SELECT period_of_report FROM research_filings
                        WHERE ticker = ? AND form = '10-K' AND period_of_report IS NOT NULL
                        ORDER BY filed_at DESC, period_of_report DESC
                        LIMIT 1""",
                        (rs, row) -> rs.getObject("period_of_report", Date.class).toLocalDate(), ticker.symbol())
                .stream().findFirst().map(FiscalCalendar::fromAnnualPeriodEnd);
    }
}
