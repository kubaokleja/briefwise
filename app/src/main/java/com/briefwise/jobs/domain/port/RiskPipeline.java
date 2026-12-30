package com.briefwise.jobs.domain.port;

import java.util.Map;

/** Outbound port: the {@code risk} step a job calls (through {@code RiskFacade}). */
public interface RiskPipeline {

    /** Applies the alert rules: {@code asOf}, {@code stale}, {@code instruments}, {@code portfolios}, {@code raised}
     * and {@code rejected}. */
    Map<String, Object> evaluateAlerts();
}
