package com.briefwise.risk.domain.port;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Inbound port of the context. */
public interface RiskQueries {

    Optional<RiskForecast> forecast(Ticker ticker);

    List<RiskForecast> forecasts(LocalDate asOf);
}
