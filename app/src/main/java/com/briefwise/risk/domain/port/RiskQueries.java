package com.briefwise.risk.domain.port;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.model.VolatilityPoint;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Inbound port of the context. */
public interface RiskQueries {

    Optional<RiskForecast> forecast(Ticker ticker);

    List<RiskForecast> forecasts(LocalDate asOf);

    /** The forecasts of the newest successful batch. */
    LatestForecasts latestForecasts();

    /**
     * @param days number of trading days, 1 to 500
     * @throws com.briefwise.shared.domain.exception.ResourceNotFoundException for an unknown ticker
     */
    List<VolatilityPoint> volatilityHistory(Ticker ticker, int days);

    record LatestForecasts(Optional<LocalDate> asOf, List<RiskForecast> forecasts) {}
}
