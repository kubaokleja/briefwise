package com.briefwise.risk.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AlertRulesTest {

    private static final LocalDate DAY = LocalDate.parse("2026-10-16");
    private static final Map<RiskBand, Double> LIMITS = Map.of(RiskBand.CONSERVATIVE, 0.015,
            RiskBand.BALANCED, 0.02, RiskBand.GROWTH, 0.035);

    private final AlertRules rules = new AlertRules(new AlertThresholds(1.5, 60, LIMITS));

    private static RiskForecast forecast(double vol, double var95) {
        return new RiskForecast(new Ticker("AAPL"), DAY, 1, vol, var95, var95 * 1.6, "garch", "v1", DAY);
    }

    private static List<Double> swings(int days) {
        return Collections.nCopies(days, 0.01);
    }

    @Test
    void volatility_above_one_and_a_half_times_the_recent_level_is_a_spike() {
        assertThat(rules.volatilitySpike(forecast(0.0151, 0.02), swings(60))).hasValueSatisfying(alert -> {
            assertThat(alert.type()).isEqualTo(AlertType.VOL_SPIKE);
            assertThat(alert.observed()).isEqualTo(0.0151);
            assertThat(alert.explanation()).isEqualTo("AAPL: the model's daily volatility figure of 1.51% for the day "
                    + "after 2026-10-16 is 1.5 times the level of the last 60 trading days (1.00%).");
        });
        assertThat(rules.volatilitySpike(forecast(0.0149, 0.02), swings(60))).isEmpty();
        assertThat(rules.volatilitySpike(forecast(0.05, 0.02), swings(59))).isEmpty();
    }

    @Test
    void a_loss_larger_than_yesterdays_var_is_a_breach() {
        assertThat(rules.varBreach(forecast(0.01, 0.02), DAY.plusDays(3), -0.031)).hasValueSatisfying(alert -> {
            assertThat(alert.asOf()).isEqualTo(DAY.plusDays(3));
            assertThat(alert.observed()).isEqualTo(0.031);
            assertThat(alert.explanation()).isEqualTo("AAPL lost 3.10% on 2026-10-19, more than its 1-day 95% VaR of "
                    + "2.00% calculated on 2026-10-16.");
        });
        assertThat(rules.varBreach(forecast(0.01, 0.02), DAY, -0.02)).isEmpty();
        assertThat(rules.varBreach(forecast(0.01, 0.02), DAY, 0.05)).isEmpty();
    }

    @Test
    void the_portfolio_limit_depends_on_the_risk_profile() {
        PortfolioVar var = new PortfolioVar(DAY, 0.0109, 0.018, 500);

        assertThat(rules.portfolioLimit("p1", "Calm", RiskBand.CONSERVATIVE, var, DAY)).hasValueSatisfying(alert ->
                assertThat(alert.explanation()).isEqualTo("Portfolio Calm: the 1-day 95% VaR of 1.80% as of "
                        + "2026-10-16 is above the 1.50% limit of the conservative profile."));
        assertThat(rules.portfolioLimit("p1", "Calm", RiskBand.BALANCED, var, DAY)).isEmpty();
    }

    @Test
    void thresholds_must_be_complete() {
        assertThatThrownBy(() -> new AlertThresholds(1.0, 60, LIMITS)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AlertThresholds(1.5, 60, Map.of(RiskBand.GROWTH, 0.03)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
