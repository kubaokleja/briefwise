package com.briefwise.risk.application;

import com.briefwise.risk.domain.event.RiskAlertRaised;
import com.briefwise.risk.domain.model.AlertRules;
import com.briefwise.risk.domain.model.AlertThresholds;
import com.briefwise.risk.domain.model.PortfolioVar;
import com.briefwise.risk.domain.model.RiskAlert;
import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.port.AlertScreening;
import com.briefwise.risk.domain.port.HeldPortfolios;
import com.briefwise.risk.domain.port.HeldPortfolios.HeldPortfolio;
import com.briefwise.risk.domain.port.PriceHistory;
import com.briefwise.risk.domain.port.QuantRuns;
import com.briefwise.risk.domain.port.RiskAlertRepository;
import com.briefwise.risk.domain.port.RiskForecastRepository;
import com.briefwise.risk.domain.port.RiskMonitoring;
import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/** Portfolio VaR on demand and the daily alert rules over the instruments somebody holds (ADR 0048). */
@Service
class RiskMonitoringService implements RiskMonitoring {

    private static final Logger log = LoggerFactory.getLogger(RiskMonitoringService.class);
    /** Calendar days of history: enough for the covariance to forget how it started. */
    private static final int HISTORY_DAYS = 730;

    private final HeldPortfolios portfolios;
    private final PriceHistory prices;
    private final RiskForecastRepository forecasts;
    private final QuantRuns runs;
    private final RiskAlertRepository alerts;
    private final AlertScreening screening;
    private final AlertThresholds thresholds;
    private final AlertRules rules;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    RiskMonitoringService(HeldPortfolios portfolios, PriceHistory prices, RiskForecastRepository forecasts,
                          QuantRuns runs, RiskAlertRepository alerts, AlertScreening screening,
                          AlertThresholds thresholds, ApplicationEventPublisher events, Clock clock) {
        this.portfolios = portfolios;
        this.prices = prices;
        this.forecasts = forecasts;
        this.runs = runs;
        this.alerts = alerts;
        this.screening = screening;
        this.thresholds = thresholds;
        this.rules = new AlertRules(thresholds);
        this.events = events;
        this.clock = clock;
    }

    @Override
    public Evaluation evaluateAlerts() {
        Optional<LocalDate> batch = runs.latestSuccessfulAsOf();
        if (batch.isEmpty()) {
            return new Evaluation(batch, true, 0, 0, 0, 0);
        }
        LocalDate asOf = batch.get();
        List<HeldPortfolio> held = portfolios.all();
        TreeSet<String> symbols = new TreeSet<>();
        held.forEach(p -> p.weights().keySet().forEach(t -> symbols.add(t.symbol())));
        Map<Ticker, NavigableMap<LocalDate, Double>> history = history(symbols.stream().map(Ticker::new).toList(),
                LocalDate.now(clock));
        boolean stale = history.values().stream()
                .anyMatch(closes -> !closes.isEmpty() && closes.lastKey().isAfter(asOf));
        if (stale) {
            log.warn("Quant batch is stale: forecasts are as of {}, prices are newer; no alerts evaluated", asOf);
            return new Evaluation(batch, true, 0, 0, 0, 0);
        }

        List<RiskAlert> found = new ArrayList<>();
        Map<String, RiskForecast> today = byTicker(forecasts.findByAsOf(asOf));
        history.forEach((ticker, closes) -> instrumentAlerts(ticker, closes, asOf, today, found));
        for (HeldPortfolio portfolio : held) {
            PortfolioVar.of(portfolio.weights(), history)
                    .flatMap(var -> rules.portfolioLimit(portfolio.id().toString(), portfolio.name(), portfolio.band(),
                            var, asOf))
                    .ifPresent(found::add);
        }

        int raised = 0;
        int rejected = 0;
        for (RiskAlert alert : found) {
            List<String> violations = screening.violations(alert.explanation());
            if (!violations.isEmpty()) {
                log.error("Alert {} for {} dropped by compliance: {}", alert.type(), alert.subject(), violations);
                rejected++;
            } else if (alerts.saveIfAbsent(alert)) {
                raised++;
                events.publishEvent(new RiskAlertRaised(alert.type(), alert.subjectType(), alert.subject(),
                        clock.instant()));
            }
        }
        return new Evaluation(batch, false, history.size(), held.size(), raised, rejected);
    }

    private void instrumentAlerts(Ticker ticker, NavigableMap<LocalDate, Double> closes, LocalDate asOf,
                                  Map<String, RiskForecast> today, List<RiskAlert> found) {
        NavigableMap<LocalDate, Double> upTo = closes.headMap(asOf, true);
        List<Double> returns = new ArrayList<>();
        Double previousClose = null;
        for (double close : upTo.values()) {
            if (previousClose != null) {
                returns.add(close / previousClose - 1);
            }
            previousClose = close;
        }
        RiskForecast forecast = today.get(ticker.symbol());
        if (forecast != null) {
            rules.volatilitySpike(forecast, returns).ifPresent(found::add);
        }
        // Yesterday's forecast against today's return. Needs a batch run on the previous trading day.
        if (!returns.isEmpty() && upTo.lastKey().equals(asOf)) {
            byTicker(forecasts.findByAsOf(upTo.lowerKey(asOf))).entrySet().stream()
                    .filter(e -> e.getKey().equals(ticker.symbol()) && !e.getValue().isStale())
                    .findFirst()
                    .flatMap(e -> rules.varBreach(e.getValue(), asOf, returns.getLast()))
                    .ifPresent(found::add);
        }
    }

    @Override
    public List<RiskAlert> alerts(LocalDate asOf) {
        return alerts.findByAsOf(asOf);
    }

    @Override
    public DayAlerts openAlerts() {
        Optional<LocalDate> asOf = runs.latestSuccessfulAsOf();
        return new DayAlerts(asOf, asOf.map(alerts::findByAsOf).orElse(List.of()));
    }

    @Override
    public PortfolioRisk portfolioRisk(UUID portfolioId) {
        HeldPortfolio portfolio = portfolios.byId(portfolioId);
        return new PortfolioRisk(portfolioId, portfolio.band(), thresholds.varLimit(portfolio.band()),
                PortfolioVar.of(portfolio.weights(),
                        history(List.copyOf(portfolio.weights().keySet()), LocalDate.now(clock))));
    }

    private Map<Ticker, NavigableMap<LocalDate, Double>> history(List<Ticker> tickers, LocalDate to) {
        Map<Ticker, NavigableMap<LocalDate, Double>> history = new HashMap<>();
        for (Ticker ticker : tickers) {
            try {
                history.put(ticker, prices.closes(ticker, to.minusDays(HISTORY_DAYS), to));
            } catch (ResourceNotFoundException e) {
                log.warn("No instrument {}: left out of the risk figures (ADR 0042)", ticker.symbol());
            }
        }
        return history;
    }

    private static Map<String, RiskForecast> byTicker(List<RiskForecast> list) {
        Map<String, RiskForecast> map = new HashMap<>();
        list.forEach(f -> map.put(f.ticker().symbol(), f));
        return map;
    }
}
