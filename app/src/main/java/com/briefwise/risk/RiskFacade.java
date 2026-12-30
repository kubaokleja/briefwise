package com.briefwise.risk;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.port.RiskQueries;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The only class other contexts may import from {@code risk}. Planned: getAlerts, evaluateAlerts (M3).
 * Methods are added with the milestone that implements them (DESIGN 6.2); no logic here, delegate only.
 */
@Component
public class RiskFacade {

    private final RiskQueries queries;

    RiskFacade(RiskQueries queries) {
        this.queries = queries;
    }

    /** The newest 1-day forecast of this instrument, if the batch has ever written one. */
    public Optional<ForecastView> getForecast(Ticker ticker) {
        return queries.forecast(ticker).map(RiskFacade::view);
    }

    public List<ForecastView> getForecasts(LocalDate asOf) {
        return queries.forecasts(asOf).stream().map(RiskFacade::view).toList();
    }

    private static ForecastView view(RiskForecast forecast) {
        return new ForecastView(forecast.ticker(), forecast.asOf(), forecast.horizonDays(), forecast.predictedVol(),
                forecast.var95(), forecast.var99(), forecast.modelName(), forecast.modelVersion(),
                forecast.dataThrough(), forecast.isStale());
    }

    public record ForecastView(Ticker ticker, LocalDate asOf, int horizonDays, double predictedVol, double var95,
                               double var99, String modelName, String modelVersion, LocalDate dataThrough,
                               boolean stale) {
    }
}
