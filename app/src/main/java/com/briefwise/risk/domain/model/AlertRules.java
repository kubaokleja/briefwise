package com.briefwise.risk.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The three rules (ADR 0048), with fixed text: numbers and facts only, no advice and no outlook beyond what the model
 * figure is. No LLM.
 */
public final class AlertRules {

    private final AlertThresholds thresholds;

    public AlertRules(AlertThresholds thresholds) {
        this.thresholds = thresholds;
    }

    /**
     * @param recentReturns daily returns up to the forecast's day, oldest first; fewer than the window gives no alert
     */
    public Optional<RiskAlert> volatilitySpike(RiskForecast forecast, List<Double> recentReturns) {
        int window = thresholds.volWindow();
        if (recentReturns.size() < window) {
            return Optional.empty();
        }
        double recent = Math.sqrt(recentReturns.subList(recentReturns.size() - window, recentReturns.size()).stream()
                .mapToDouble(r -> r * r).average().orElse(0));
        double limit = thresholds.volSpikeRatio() * recent;
        if (recent == 0 || forecast.predictedVol() <= limit) {
            return Optional.empty();
        }
        String ticker = forecast.ticker().symbol();
        return Optional.of(new RiskAlert(AlertType.VOL_SPIKE, SubjectType.INSTRUMENT, ticker, forecast.asOf(),
                forecast.predictedVol(), limit, String.format(Locale.ROOT,
                "%s: the model's daily volatility figure of %s for the day after %s is %.1f times the level of the "
                        + "last %d trading days (%s).", ticker, percent(forecast.predictedVol()), forecast.asOf(),
                forecast.predictedVol() / recent, window, percent(recent)), forecast.modelName(), forecast.modelVersion(),
                forecast.dataThrough()));
    }

    /**
     * @param previous the forecast made the trading day before {@code day}
     * @param dayReturn the return of {@code day}
     */
    public Optional<RiskAlert> varBreach(RiskForecast previous, LocalDate day, double dayReturn) {
        if (dayReturn >= -previous.var95()) {
            return Optional.empty();
        }
        String ticker = previous.ticker().symbol();
        return Optional.of(new RiskAlert(AlertType.VAR_BREACH, SubjectType.INSTRUMENT, ticker, day, -dayReturn,
                previous.var95(), String.format(Locale.ROOT,
                "%s lost %s on %s, more than its 1-day 95%% VaR of %s calculated on %s.", ticker, percent(-dayReturn),
                day, percent(previous.var95()), previous.asOf()), previous.modelName(), previous.modelVersion(),
                previous.dataThrough()));
    }

    /** @param day the batch day the alert belongs to; the figure itself may use prices up to an earlier day */
    public Optional<RiskAlert> portfolioLimit(String portfolioId, String name, RiskBand band, PortfolioVar var,
                                              LocalDate day) {
        double limit = thresholds.varLimit(band);
        if (var.var95() <= limit) {
            return Optional.empty();
        }
        return Optional.of(new RiskAlert(AlertType.PORTFOLIO_VAR_LIMIT, SubjectType.PORTFOLIO, portfolioId, day,
                var.var95(), limit, String.format(Locale.ROOT,
                "Portfolio %s: the 1-day 95%% VaR of %s as of %s is above the %s limit of the %s profile.", name,
                percent(var.var95()), var.asOf(), percent(limit), band.name().toLowerCase(Locale.ROOT)),
                PortfolioVar.MODEL_NAME, PortfolioVar.MODEL_VERSION, var.asOf()));
    }

    private static String percent(double fraction) {
        return String.format(Locale.ROOT, "%.2f%%", fraction * 100);
    }
}
