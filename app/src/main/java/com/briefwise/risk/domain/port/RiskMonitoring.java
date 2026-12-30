package com.briefwise.risk.domain.port;

import com.briefwise.risk.domain.model.PortfolioVar;
import com.briefwise.risk.domain.model.RiskAlert;
import com.briefwise.risk.domain.model.RiskBand;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Inbound port: portfolio risk and alerts. */
public interface RiskMonitoring {

    Evaluation evaluateAlerts();

    /** The alerts of that day. */
    List<RiskAlert> alerts(LocalDate asOf);

    /** The alerts of the newest successful batch's day: what is open now. */
    DayAlerts openAlerts();

    PortfolioRisk portfolioRisk(UUID portfolioId);

    /**
     * @param asOf     day of the batch the rules ran on; empty when there has been none
     * @param stale    the batch is older than the prices: nothing was evaluated
     * @param rejected alerts the compliance check did not let through
     */
    record Evaluation(Optional<LocalDate> asOf, boolean stale, int instruments, int portfolios, int raised,
                      int rejected) {}

    record DayAlerts(Optional<LocalDate> asOf, List<RiskAlert> alerts) {}

    /** @param var empty when the holdings share too little price history */
    record PortfolioRisk(UUID portfolioId, RiskBand band, double limit, Optional<PortfolioVar> var) {}
}
