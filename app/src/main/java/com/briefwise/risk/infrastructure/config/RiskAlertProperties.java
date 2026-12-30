package com.briefwise.risk.infrastructure.config;

import com.briefwise.risk.domain.model.RiskBand;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code briefwise.risk.alerts.*} (ADR 0048). */
@ConfigurationProperties("briefwise.risk.alerts")
record RiskAlertProperties(double volSpikeRatio, int volWindowDays, Map<RiskBand, Double> varLimits) {
}
