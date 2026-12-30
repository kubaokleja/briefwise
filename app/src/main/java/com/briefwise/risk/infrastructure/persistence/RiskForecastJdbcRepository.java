package com.briefwise.risk.infrastructure.persistence;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.port.RiskForecastRepository;
import com.briefwise.shared.domain.model.Ticker;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Plain SQL: the rows are written by the Python batch, so there is no entity life cycle to manage. */
@Component
class RiskForecastJdbcRepository implements RiskForecastRepository {

    private static final String COLUMNS = "ticker, as_of, horizon_days, predicted_vol, var_95, var_99, model_name, "
            + "model_version, data_through";

    private final JdbcTemplate jdbc;

    RiskForecastJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<RiskForecast> findLatest(Ticker ticker) {
        return jdbc.query("SELECT " + COLUMNS + " FROM risk_forecasts WHERE ticker = ? AND horizon_days = 1 "
                        + "ORDER BY as_of DESC, updated_at DESC LIMIT 1",
                RiskForecastJdbcRepository::map, ticker.symbol()).stream().findFirst();
    }

    @Override
    public List<RiskForecast> findSince(Ticker ticker, LocalDate from) {
        return jdbc.query("SELECT DISTINCT ON (as_of) " + COLUMNS + " FROM risk_forecasts "
                        + "WHERE ticker = ? AND as_of >= ? AND horizon_days = 1 ORDER BY as_of, updated_at DESC",
                RiskForecastJdbcRepository::map, ticker.symbol(), from);
    }

    @Override
    public List<RiskForecast> findByAsOf(LocalDate asOf) {
        return jdbc.query("SELECT DISTINCT ON (ticker) " + COLUMNS + " FROM risk_forecasts "
                        + "WHERE as_of = ? AND horizon_days = 1 ORDER BY ticker, updated_at DESC",
                RiskForecastJdbcRepository::map, asOf);
    }

    private static RiskForecast map(ResultSet row, int index) throws SQLException {
        return new RiskForecast(new Ticker(row.getString("ticker")), row.getObject("as_of", LocalDate.class),
                row.getInt("horizon_days"), row.getDouble("predicted_vol"), row.getDouble("var_95"),
                row.getDouble("var_99"), row.getString("model_name"), row.getString("model_version"),
                row.getObject("data_through", LocalDate.class));
    }
}
