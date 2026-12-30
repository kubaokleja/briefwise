package com.briefwise.market.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.util.List;

/**
 * Result of a price refresh (ADR 0043).
 *
 * @param tickersRead    snapshot files found
 * @param rowsRead       closes in those files
 * @param rowsInserted   new dates
 * @param rowsUpdated    stored dates whose close or volume changed (splits and dividends rewrite adjusted history)
 * @param unknownTickers snapshot files without a matching instrument; skipped
 * @param rejected       tickers left untouched because their new history does not cover what is stored
 */
public record RefreshSummary(int tickersRead, int rowsRead, int rowsInserted, int rowsUpdated,
                             List<Ticker> unknownTickers, List<Rejection> rejected) {

    public record Rejection(Ticker ticker, String reason) {}

    public RefreshSummary {
        unknownTickers = List.copyOf(unknownTickers);
        rejected = List.copyOf(rejected);
    }
}
