package com.briefwise.research.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.Cik;
import com.briefwise.research.domain.model.ContentHash;
import com.briefwise.research.domain.model.Filing;
import com.briefwise.research.domain.model.FilingRef;
import com.briefwise.research.domain.model.FilingSection;
import com.briefwise.research.domain.model.FilingType;
import com.briefwise.research.domain.model.FiscalCalendar;
import com.briefwise.research.domain.model.ScreenedSection;
import com.briefwise.research.domain.model.Screening;
import com.briefwise.research.domain.port.FilingRepository;
import com.briefwise.research.domain.port.FiscalCalendars;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** The fiscal year-end month from the latest stored 10-K's period of report (ADR 0037). */
class JdbcFiscalCalendarsIT extends AbstractIntegrationTest {

    @Autowired
    FiscalCalendars calendars;

    @Autowired
    FilingRepository filings;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM research_filings");
    }

    @Test
    void the_latest_annual_report_decides_and_quarterly_or_current_reports_do_not() {
        store("AAPL", "0000320193-25-000079", FilingType.TEN_K, "2025-10-31", "2025-06-28");   // older: ignored
        store("AAPL", "0000320193-26-000026", FilingType.TEN_K, "2026-11-03", "2026-09-26");
        store("AAPL", "0000320193-26-000011", FilingType.TEN_Q, "2026-08-01", "2026-06-27");
        store("NVDA", "0001045810-26-000021", FilingType.TEN_K, "2026-02-25", "2026-02-01");   // 53-week year
        store("JPM", "0001628280-26-065582", FilingType.EIGHT_K, "2026-10-13", "2026-10-13");

        assertThat(calendars.of(new Ticker("AAPL"))).contains(new FiscalCalendar(Month.SEPTEMBER));
        assertThat(calendars.of(new Ticker("NVDA"))).contains(new FiscalCalendar(Month.JANUARY));
        assertThat(calendars.of(new Ticker("JPM"))).isEmpty();      // only an 8-K
        assertThat(calendars.of(new Ticker("MSFT"))).isEmpty();     // nothing stored
    }

    @Test
    void a_ten_k_without_a_period_of_report_does_not_count() {
        store("KO", "0000021344-26-000008", FilingType.TEN_K, "2026-02-20", null);

        assertThat(calendars.of(new Ticker("KO"))).isEmpty();
    }

    private void store(String ticker, String accession, FilingType form, String filedAt, String reportDate) {
        List<ScreenedSection> sections = List.of(new ScreenedSection(UUID.randomUUID(),
                new FilingSection("1A", "Risk Factors", "Risk text."), Screening.CLEAN));
        FilingRef ref = new FilingRef(new AccessionNo(accession), new Cik("320193"), form, LocalDate.parse(filedAt),
                Optional.ofNullable(reportDate).map(LocalDate::parse), "doc.htm", Set.of());
        filings.insert(new Filing(UUID.randomUUID(), new Ticker(ticker), ref, "https://www.sec.gov/x",
                "html-2/sections-2", ContentHash.of(sections.stream().map(ScreenedSection::section).toList()),
                sections));
    }
}
