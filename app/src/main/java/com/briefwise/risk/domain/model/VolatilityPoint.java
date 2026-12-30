package com.briefwise.risk.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;

/**
 * One trading day of the volatility chart: what the instrument did over the {@value #WINDOW} days up to that day, and
 * what the model forecast from that day, if a batch ran.
 *
 * @param realisedVol root mean square of the daily returns in the window; empty with less history than the window
 */
public record VolatilityPoint(LocalDate date, Optional<Double> realisedVol, Optional<RiskForecast> forecast) {

    public static final int WINDOW = 21;

    /** The newest {@code days} trading days, oldest first. */
    public static List<VolatilityPoint> series(NavigableMap<LocalDate, Double> closes,
                                               Map<LocalDate, RiskForecast> forecasts, int days) {
        List<LocalDate> dates = new ArrayList<>(closes.keySet());
        double[] squared = new double[dates.size()];
        for (int i = 1; i < dates.size(); i++) {
            double r = closes.get(dates.get(i)) / closes.get(dates.get(i - 1)) - 1;
            squared[i] = r * r;
        }
        List<VolatilityPoint> points = new ArrayList<>();
        for (int i = Math.max(0, dates.size() - days); i < dates.size(); i++) {
            Optional<Double> realised = Optional.empty();
            if (i >= WINDOW) {
                double sum = 0;
                for (int j = i - WINDOW + 1; j <= i; j++) {
                    sum += squared[j];
                }
                realised = Optional.of(Math.sqrt(sum / WINDOW));
            }
            points.add(new VolatilityPoint(dates.get(i), realised, Optional.ofNullable(forecasts.get(dates.get(i)))));
        }
        return points;
    }
}
