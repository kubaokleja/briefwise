package com.briefwise.risk.infrastructure.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.market.MarketFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Mirrors the cases in docs/api.http: happy path, 404, 400. */
class RiskControllerIT extends AbstractIntegrationTest {

    private static final String TECH_GROWTH = "b0000000-0000-4000-8000-000000000003";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MarketFacade market;

    @BeforeEach
    void prices() {
        clean();
        market.importPriceSnapshot();
    }

    @AfterEach
    void clean() {
        jdbc.execute("TRUNCATE risk_forecasts, quant_runs, risk_alerts, daily_prices");
    }

    private void batchOn(String day) {
        jdbc.update("""
                INSERT INTO quant_runs (as_of, model_name, status, rows_written, started_at, finished_at)
                VALUES (?::date, 'garch', 'SUCCEEDED', 1, now(), now())
                """, day);
        jdbc.update("""
                INSERT INTO risk_forecasts (ticker, as_of, horizon_days, predicted_vol, var_95, var_99, model_name,
                    model_version, data_through)
                VALUES ('AAPL', ?::date, 1, 0.02, 0.03, 0.05, 'garch', 'v1', ?::date)
                """, day, day);
    }

    @Test
    void forecasts_come_with_model_and_day_and_are_empty_before_the_first_batch() throws Exception {
        mvc.perform(get("/api/risk/forecasts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").isEmpty())
                .andExpect(jsonPath("$.forecasts").isEmpty());

        batchOn("2026-10-16");

        mvc.perform(get("/api/risk/forecasts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-10-16"))
                .andExpect(jsonPath("$.forecasts[0].ticker").value("AAPL"))
                .andExpect(jsonPath("$.forecasts[0].modelName").value("garch"))
                .andExpect(jsonPath("$.forecasts[0].dataThrough").value("2026-10-16"));
    }

    @Test
    void volatility_history_puts_the_forecast_on_the_day_it_was_made() throws Exception {
        batchOn("2026-10-16");

        mvc.perform(get("/api/risk/instruments/aapl/volatility?days=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ticker").value("AAPL"))
                .andExpect(jsonPath("$.points.length()").value(5))
                .andExpect(jsonPath("$.points[0].predictedVol").isEmpty())
                .andExpect(jsonPath("$.points[4].date").value("2026-10-16"))
                .andExpect(jsonPath("$.points[4].realisedVol").isNumber())
                .andExpect(jsonPath("$.points[4].predictedVol").value(0.02));
    }

    @Test
    void unknown_ticker_is_404_and_bad_input_is_400() throws Exception {
        mvc.perform(get("/api/risk/instruments/ZZZZ/volatility")).andExpect(status().isNotFound());
        mvc.perform(get("/api/risk/instruments/not a ticker/volatility")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/risk/instruments/AAPL/volatility?days=0")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/risk/instruments/AAPL/volatility?days=501")).andExpect(status().isBadRequest());
    }

    @Test
    void portfolio_risk() throws Exception {
        mvc.perform(get("/api/risk/portfolios/" + TECH_GROWTH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskProfile").value("GROWTH"))
                .andExpect(jsonPath("$.var95Limit").value(0.035))
                .andExpect(jsonPath("$.modelName").value("portfolio-ewma-normal"))
                .andExpect(jsonPath("$.dataThrough").value("2026-10-16"));
        mvc.perform(get("/api/risk/portfolios/00000000-0000-4000-8000-0000000000ff"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/risk/portfolios/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test
    void open_alerts_are_those_of_the_newest_batch() throws Exception {
        batchOn("2026-10-16");
        jdbc.update("""
                INSERT INTO risk_alerts (alert_type, subject_type, subject, as_of, observed, threshold, explanation,
                    model_name, model_version, data_through)
                VALUES ('VOL_SPIKE', 'INSTRUMENT', 'AAPL', '2026-10-15', 0.04, 0.03, 'old', 'garch', 'v1', '2026-10-15'),
                       ('VOL_SPIKE', 'INSTRUMENT', 'AAPL', '2026-10-16', 0.05, 0.03, 'new', 'garch', 'v1', '2026-10-16')
                """);

        mvc.perform(get("/api/risk/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.asOf").value("2026-10-16"))
                .andExpect(jsonPath("$.alerts.length()").value(1))
                .andExpect(jsonPath("$.alerts[0].explanation").value("new"))
                .andExpect(jsonPath("$.alerts[0].modelName").value("garch"));
        mvc.perform(get("/api/risk/alerts?date=2026-10-15"))
                .andExpect(jsonPath("$.alerts[0].explanation").value("old"));
        mvc.perform(get("/api/risk/alerts?date=yesterday")).andExpect(status().isBadRequest());
    }
}
