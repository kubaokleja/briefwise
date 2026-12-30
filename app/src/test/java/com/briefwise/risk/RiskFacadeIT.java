package com.briefwise.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.risk.RiskFacade.ForecastView;
import com.briefwise.shared.domain.model.Ticker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Java-Python contract (ADR 0047): rows are written with the very SQL files the batch runs, so a column the batch
 * and Flyway disagree on fails here. Every test is rolled back.
 */
@Transactional
class RiskFacadeIT extends AbstractIntegrationTest {

    private static final Path BATCH_SQL = Path.of("..", "quant", "src", "briefwise_quant", "sql");
    private static final LocalDate DAY = LocalDate.parse("2099-03-02");

    @Autowired
    RiskFacade facade;

    @Autowired
    NamedParameterJdbcTemplate jdbc;

    private static String batchSql(String name) throws IOException {
        return Files.readString(BATCH_SQL.resolve(name + ".sql")).replaceAll("%\\((\\w+)\\)s", ":$1");
    }

    private void write(String ticker, LocalDate asOf, String model, double vol, LocalDate dataThrough)
            throws IOException {
        jdbc.update(batchSql("upsert_forecast"), Map.of("ticker", ticker, "as_of", asOf, "horizon_days", 1,
                "predicted_vol", vol, "var_95", 0.02, "var_99", 0.03, "model_name", model,
                "model_version", "test-1", "data_through", dataThrough));
    }

    @Test
    void the_newest_forecast_of_a_ticker_is_returned() throws IOException {
        write("AAPL", DAY.minusDays(3), "garch", 0.011, DAY.minusDays(3));
        write("AAPL", DAY, "garch", 0.012, DAY);

        ForecastView forecast = facade.getForecast(new Ticker("AAPL")).orElseThrow();

        assertThat(forecast.asOf()).isEqualTo(DAY);
        assertThat(forecast.predictedVol()).isEqualTo(0.012);
        assertThat(forecast.var99()).isEqualTo(0.03);
        assertThat(forecast.stale()).isFalse();
    }

    @Test
    void a_rerun_of_the_batch_updates_the_row() throws IOException {
        write("AAPL", DAY, "garch", 0.011, DAY);
        write("AAPL", DAY, "garch", 0.019, DAY.minusDays(1));

        assertThat(facade.getForecasts(DAY)).singleElement().satisfies(forecast -> {
            assertThat(forecast.predictedVol()).isEqualTo(0.019);
            assertThat(forecast.stale()).isTrue();
        });
    }

    @Test
    void one_forecast_per_ticker_and_day() throws IOException {
        write("MSFT", DAY, "garch", 0.015, DAY);
        write("AAPL", DAY, "garch", 0.012, DAY);

        assertThat(facade.getForecasts(DAY)).extracting(f -> f.ticker().symbol()).containsExactly("AAPL", "MSFT");
        assertThat(facade.getForecasts(DAY.plusDays(1))).isEmpty();
    }

    @Test
    void an_unknown_ticker_has_no_forecast() {
        assertThat(facade.getForecast(new Ticker("ZZZZ"))).isEmpty();
    }

    @Test
    void the_run_row_of_the_batch_fits_the_table() throws IOException {
        Map<String, Object> run = new HashMap<>();
        run.put("as_of", DAY);
        run.put("model_name", "garch");
        run.put("status", "SUCCEEDED");
        run.put("rows_written", 36);
        run.put("error", null);
        run.put("started_at", Timestamp.from(Instant.parse("2099-03-02T04:31:00Z")));
        run.put("finished_at", Timestamp.from(Instant.parse("2099-03-02T04:31:05Z")));

        assertThat(jdbc.update(batchSql("insert_run"), run)).isEqualTo(1);
    }
}
