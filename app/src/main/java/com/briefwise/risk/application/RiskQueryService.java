package com.briefwise.risk.application;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.model.VolatilityPoint;
import com.briefwise.risk.domain.port.PriceHistory;
import com.briefwise.risk.domain.port.QuantRuns;
import com.briefwise.risk.domain.port.RiskForecastRepository;
import com.briefwise.risk.domain.port.RiskQueries;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

@Service
class RiskQueryService implements RiskQueries {

    private static final int MAX_DAYS = 500;
    /** Calendar days; more than {@code MAX_DAYS} trading days plus the realised-volatility window. */
    private static final int LOOKBACK_DAYS = 1100;

    private final RiskForecastRepository repository;
    private final QuantRuns runs;
    private final PriceHistory prices;
    private final Clock clock;

    RiskQueryService(RiskForecastRepository repository, QuantRuns runs, PriceHistory prices, Clock clock) {
        this.repository = repository;
        this.runs = runs;
        this.prices = prices;
        this.clock = clock;
    }

    @Override
    public Optional<RiskForecast> forecast(Ticker ticker) {
        return repository.findLatest(ticker);
    }

    @Override
    public List<RiskForecast> forecasts(LocalDate asOf) {
        return repository.findByAsOf(asOf);
    }

    @Override
    public LatestForecasts latestForecasts() {
        Optional<LocalDate> asOf = runs.latestSuccessfulAsOf();
        return new LatestForecasts(asOf, asOf.map(repository::findByAsOf).orElse(List.of()));
    }

    @Override
    public List<VolatilityPoint> volatilityHistory(Ticker ticker, int days) {
        if (days < 1 || days > MAX_DAYS) {
            throw new IllegalArgumentException("days must be between 1 and " + MAX_DAYS);
        }
        LocalDate today = LocalDate.now(clock);
        // Always the longest window: counting back from today by the request would miss everything when prices lag.
        LocalDate from = today.minusDays(LOOKBACK_DAYS);
        NavigableMap<LocalDate, Double> closes = prices.closes(ticker, from, today);
        return VolatilityPoint.series(closes, repository.findSince(ticker, from).stream()
                .collect(Collectors.toMap(RiskForecast::asOf, Function.identity())), days);
    }
}
