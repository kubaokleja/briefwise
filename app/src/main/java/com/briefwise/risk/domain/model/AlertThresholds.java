package com.briefwise.risk.domain.model;

import java.util.Map;

/**
 * @param volSpikeRatio forecast volatility above this multiple of the recent realised volatility raises an alert
 * @param volWindow     number of daily returns the recent volatility is measured over
 * @param varLimits     1-day 95% portfolio VaR limit per risk band, as a fraction (0.015 = 1.5%)
 */
public record AlertThresholds(double volSpikeRatio, int volWindow, Map<RiskBand, Double> varLimits) {

    public AlertThresholds {
        varLimits = Map.copyOf(varLimits);
        if (!(volSpikeRatio > 1) || volWindow < 2) {
            throw new IllegalArgumentException("Invalid volatility rule: ratio=" + volSpikeRatio + " window=" + volWindow);
        }
        for (RiskBand band : RiskBand.values()) {
            Double limit = varLimits.get(band);
            if (limit == null || !(limit > 0)) {
                throw new IllegalArgumentException("Missing or invalid VaR limit for " + band);
            }
        }
    }

    public double varLimit(RiskBand band) {
        return varLimits.get(band);
    }
}
