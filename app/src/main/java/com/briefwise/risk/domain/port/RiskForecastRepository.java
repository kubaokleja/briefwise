package com.briefwise.risk.domain.port;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Read side of the {@code risk_forecasts} table. When a day has forecasts of two models, the last written wins. */
public interface RiskForecastRepository {

    /** The 1-day forecast of the newest day this ticker has one for. */
    Optional<RiskForecast> findLatest(Ticker ticker);

    /** The 1-day forecasts made from that day on, at most one per day, oldest first. */
    List<RiskForecast> findSince(Ticker ticker, LocalDate from);

    /** One 1-day forecast per ticker for that day, ordered by ticker. */
    List<RiskForecast> findByAsOf(LocalDate asOf);
}
