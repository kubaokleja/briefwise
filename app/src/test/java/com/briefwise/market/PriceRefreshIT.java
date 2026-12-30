package com.briefwise.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.market.MarketFacade.RefreshSummaryView;
import com.briefwise.shared.domain.model.Ticker;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** The refresh against the committed snapshot (ADR 0043), rolled back like {@link PriceSnapshotImportIT}. */
@Transactional
class PriceRefreshIT extends AbstractIntegrationTest {

    @Autowired
    MarketFacade facade;

    @Autowired
    JdbcTemplate jdbc;

    private static final String AAPL_ROWS =
            " FROM daily_prices WHERE instrument_id = (SELECT id FROM instruments WHERE ticker = 'AAPL')";

    private BigDecimal aaplClose(String date) {
        return jdbc.queryForObject("SELECT close" + AAPL_ROWS + " AND trade_date = ?::date", BigDecimal.class, date);
    }

    @Test
    void new_days_are_inserted_and_a_second_run_changes_nothing() {
        RefreshSummaryView first = facade.refreshPrices();
        RefreshSummaryView second = facade.refreshPrices();

        assertThat(first.rowsInserted()).isEqualTo(first.rowsRead());
        assertThat(first.rowsUpdated()).isZero();
        assertThat(second.rowsInserted()).isZero();
        assertThat(second.rowsUpdated()).isZero();
        assertThat(second.rejected()).isEmpty();
    }

    @Test
    void a_changed_adjusted_close_is_overwritten() {
        facade.importPriceSnapshot();
        BigDecimal original = aaplClose("2026-10-16");
        jdbc.update("UPDATE daily_prices SET close = close * 2 WHERE trade_date = '2026-10-16' AND instrument_id = "
                + "(SELECT id FROM instruments WHERE ticker = 'AAPL')");

        RefreshSummaryView summary = facade.refreshPrices();

        assertThat(summary.rowsUpdated()).isEqualTo(1);
        assertThat(aaplClose("2026-10-16")).isEqualByComparingTo(original);
    }

    @Test
    void a_ticker_whose_new_history_lacks_a_stored_date_is_left_untouched() {
        facade.importPriceSnapshot();
        jdbc.update("""
                INSERT INTO daily_prices (instrument_id, trade_date, close, volume)
                SELECT id, DATE '2099-01-01', 1, 1 FROM instruments WHERE ticker = 'AAPL'
                """);
        jdbc.update("UPDATE daily_prices SET close = 1 WHERE trade_date = '2026-10-16' AND instrument_id = "
                + "(SELECT id FROM instruments WHERE ticker = 'AAPL')");

        RefreshSummaryView summary = facade.refreshPrices();

        assertThat(summary.rejected()).singleElement()
                .satisfies(r -> assertThat(r.ticker()).isEqualTo(new Ticker("AAPL")));
        assertThat(aaplClose("2026-10-16")).isEqualByComparingTo("1");
    }
}
