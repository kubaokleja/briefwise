package com.briefwise.risk.application;

import com.briefwise.risk.domain.model.RiskForecast;
import com.briefwise.risk.domain.port.RiskForecastRepository;
import com.briefwise.risk.domain.port.RiskQueries;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
class RiskQueryService implements RiskQueries {

    private final RiskForecastRepository repository;

    RiskQueryService(RiskForecastRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<RiskForecast> forecast(Ticker ticker) {
        return repository.findLatest(ticker);
    }

    @Override
    public List<RiskForecast> forecasts(LocalDate asOf) {
        return repository.findByAsOf(asOf);
    }
}
