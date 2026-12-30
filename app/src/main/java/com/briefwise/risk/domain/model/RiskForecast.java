package com.briefwise.risk.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.Objects;

/**
 * One instrument's forecast as the quant batch wrote it (ADR 0047).
 *
 * @param asOf         the forecast is for the first trading day after this day
 * @param predictedVol daily standard deviation of the log return, not annualised
 * @param var95        positive loss fraction over the horizon (0.025 = 2.5%)
 * @param dataThrough  last close that was used; earlier than {@code asOf} when this instrument's prices are stale
 */
public record RiskForecast(Ticker ticker, LocalDate asOf, int horizonDays, double predictedVol, double var95,
                           double var99, String modelName, String modelVersion, LocalDate dataThrough) {

    public RiskForecast {
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(asOf, "asOf");
        Objects.requireNonNull(modelName, "modelName");
        Objects.requireNonNull(modelVersion, "modelVersion");
        Objects.requireNonNull(dataThrough, "dataThrough");
        if (horizonDays < 1) {
            throw new IllegalArgumentException("horizonDays must be positive: " + horizonDays);
        }
        if (!(predictedVol > 0) || !(var95 > 0) || !(var99 >= var95)) {
            throw new IllegalArgumentException("Invalid risk figures for " + ticker.symbol() + ": vol="
                    + predictedVol + " var95=" + var95 + " var99=" + var99);
        }
        if (dataThrough.isAfter(asOf)) {
            throw new IllegalArgumentException("dataThrough " + dataThrough + " is after asOf " + asOf);
        }
    }

    public boolean isStale() {
        return dataThrough.isBefore(asOf);
    }
}
