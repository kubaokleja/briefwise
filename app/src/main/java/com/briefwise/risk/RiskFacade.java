package com.briefwise.risk;

import com.briefwise.risk.domain.model.PortfolioVar;
import com.briefwise.risk.domain.model.RiskAlert;
import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.port.RiskMonitoring;
import com.briefwise.risk.domain.port.RiskQueries;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The only class other contexts may import from {@code risk}.
 * Methods are added with the milestone that implements them (DESIGN 6.2); no logic here, delegate only.
 */
@Component
public class RiskFacade {

    private final RiskQueries queries;
    private final RiskMonitoring monitoring;

    RiskFacade(RiskQueries queries, RiskMonitoring monitoring) {
        this.queries = queries;
        this.monitoring = monitoring;
    }

    /** Applies the alert rules to the newest batch. Running it again adds nothing. */
    public EvaluationView evaluateAlerts() {
        RiskMonitoring.Evaluation e = monitoring.evaluateAlerts();
        return new EvaluationView(e.asOf(), e.stale(), e.instruments(), e.portfolios(), e.raised(), e.rejected());
    }

    public List<AlertView> getAlerts(LocalDate asOf) {
        return monitoring.alerts(asOf).stream().map(RiskFacade::view).toList();
    }

    /** The alerts of the newest successful batch's day. */
    public AlertsView getOpenAlerts() {
        RiskMonitoring.DayAlerts open = monitoring.openAlerts();
        return new AlertsView(open.asOf(), open.alerts().stream().map(RiskFacade::view).toList());
    }

    public LatestForecastsView getLatestForecasts() {
        RiskQueries.LatestForecasts latest = queries.latestForecasts();
        return new LatestForecastsView(latest.asOf(), latest.forecasts().stream().map(RiskFacade::view).toList());
    }

    /** @throws com.briefwise.shared.domain.exception.ResourceNotFoundException for an unknown ticker */
    public List<VolatilityPointView> getVolatilityHistory(Ticker ticker, int days) {
        return queries.volatilityHistory(ticker, days).stream()
                .map(p -> new VolatilityPointView(p.date(), p.realisedVol(), p.forecast().map(RiskFacade::view)))
                .toList();
    }

    /** @throws com.briefwise.shared.domain.exception.ResourceNotFoundException if the portfolio does not exist */
    public PortfolioRiskView getPortfolioRisk(UUID portfolioId) {
        RiskMonitoring.PortfolioRisk risk = monitoring.portfolioRisk(portfolioId);
        return new PortfolioRiskView(portfolioId, risk.band().name(), risk.limit(), risk.var().map(
                v -> new PortfolioVarView(v.asOf(), v.predictedVol(), v.var95(), v.observations(),
                        PortfolioVar.MODEL_NAME, PortfolioVar.MODEL_VERSION)));
    }

    private static AlertView view(RiskAlert alert) {
        return new AlertView(alert.type().name(), alert.subjectType().name(), alert.subject(), alert.asOf(),
                alert.observed(), alert.threshold(), alert.explanation(), alert.modelName(), alert.modelVersion(),
                alert.dataThrough());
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

    public record EvaluationView(Optional<LocalDate> asOf, boolean stale, int instruments, int portfolios, int raised,
                                 int rejected) {
    }

    /** {@code type} is an alert type name; {@code subject} a ticker or a portfolio id. */
    public record AlertView(String type, String subjectType, String subject, LocalDate asOf, double observed,
                            double threshold, String explanation, String modelName, String modelVersion,
                            LocalDate dataThrough) {
    }

    public record AlertsView(Optional<LocalDate> asOf, List<AlertView> alerts) {
    }

    public record LatestForecastsView(Optional<LocalDate> asOf, List<ForecastView> forecasts) {
    }

    /** {@code realisedVol} is over the {@value com.briefwise.risk.domain.model.VolatilityPoint#WINDOW} days to {@code date}. */
    public record VolatilityPointView(LocalDate date, Optional<Double> realisedVol, Optional<ForecastView> forecast) {
    }

    /** {@code limit} and {@code var95} are fractions; {@code var} is empty with too little price history. */
    public record PortfolioRiskView(UUID portfolioId, String riskProfile, double limit,
                                    Optional<PortfolioVarView> var) {
    }

    public record PortfolioVarView(LocalDate asOf, double predictedVol, double var95, int observations,
                                   String modelName, String modelVersion) {
    }
}
