package com.briefwise.risk.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeSet;

/**
 * 1-day 95% VaR of a portfolio (ADR 0048): an exponentially weighted (RiskMetrics) covariance of the holdings with
 * normal quantiles. With today's weights held fixed, {@code w' Sigma w} equals the weighted variance of the series
 * "what today's mix would have returned", so only that series is needed. Diversification is in it: holdings that move
 * against each other shrink the series.
 *
 * @param predictedVol daily standard deviation of the portfolio return
 * @param var95        positive loss fraction (0.015 = 1.5%)
 * @param observations number of daily returns used
 */
public record PortfolioVar(LocalDate asOf, double predictedVol, double var95, int observations) {

    public static final String MODEL_NAME = "portfolio-ewma-normal";
    public static final String MODEL_VERSION = "1-lambda0.94";

    private static final double LAMBDA = 0.94;
    private static final double Z_95 = 1.6448536269514722;
    /** Returns used to start the recursion; also the least history for which a figure is given. */
    static final int SEED_DAYS = 60;

    /**
     * @param weights fraction of the portfolio per holding
     * @param closes  adjusted closes per holding, same keys as {@code weights}
     * @return empty when the holdings share fewer than {@value #SEED_DAYS} returns
     */
    public static <K> Optional<PortfolioVar> of(Map<K, Double> weights, Map<K, NavigableMap<LocalDate, Double>> closes) {
        if (weights.isEmpty()) {
            return Optional.empty();
        }
        TreeSet<LocalDate> shared = null;
        for (K holding : weights.keySet()) {
            NavigableMap<LocalDate, Double> history = closes.getOrDefault(holding, java.util.Collections.emptyNavigableMap());
            if (shared == null) {
                shared = new TreeSet<>(history.keySet());
            } else {
                shared.retainAll(history.keySet());
            }
        }
        List<LocalDate> dates = new ArrayList<>(shared);
        int observations = dates.size() - 1;
        if (observations < SEED_DAYS) {
            return Optional.empty();
        }
        double[] returns = new double[observations];
        weights.forEach((holding, weight) -> {
            NavigableMap<LocalDate, Double> history = closes.get(holding);
            for (int i = 0; i < observations; i++) {
                returns[i] += weight * (history.get(dates.get(i + 1)) / history.get(dates.get(i)) - 1);
            }
        });
        double variance = 0;
        for (int i = 0; i < SEED_DAYS; i++) {
            variance += returns[i] * returns[i] / SEED_DAYS;
        }
        for (double r : returns) {
            variance = LAMBDA * variance + (1 - LAMBDA) * r * r;
        }
        double vol = Math.sqrt(variance);
        return Optional.of(new PortfolioVar(dates.getLast(), vol, Z_95 * vol, observations));
    }
}
