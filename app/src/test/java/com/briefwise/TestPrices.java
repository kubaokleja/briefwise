package com.briefwise;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Closes that give the seeded "Core Balanced" holdings round weights (ADR 0042: weights are derived from prices):
 * SPY 0.30, AGG 0.20, AAPL and MSFT 0.15, JPM and JNJ 0.10. Two identical closes per instrument, dated 2099 so they
 * are the latest; call {@link #delete} afterwards.
 */
public final class TestPrices {

    private TestPrices() {
    }

    public static void insertCoreBalanced(JdbcTemplate jdbc) {
        String[][] closes = {{"SPY", "491.4"}, {"AGG", "81.9"}, {"AAPL", "153.5625"}, {"MSFT", "351"},
                {"JPM", "182"}, {"JNJ", "126"}};
        for (String[] close : closes) {
            for (String date : new String[] {"2099-01-01", "2099-01-02"}) {
                jdbc.update("""
                        INSERT INTO daily_prices (instrument_id, trade_date, close, volume)
                        SELECT id, ?::date, ?::numeric, 1000 FROM instruments WHERE ticker = ?
                        """, date, close[1], close[0]);
            }
        }
    }

    public static void delete(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM daily_prices WHERE trade_date >= '2099-01-01'");
    }
}
