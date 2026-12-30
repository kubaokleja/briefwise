package com.briefwise.jobs.domain.port;

import java.util.Map;

/** Outbound port: the {@code market} steps a job calls (through {@code MarketFacade}). */
public interface MarketPipeline {

    /**
     * Refreshes stored prices from the snapshot directory: {@code tickersRead}, {@code rowsInserted},
     * {@code rowsUpdated}, {@code unknownTickers}, {@code rejected} and {@code rejectedCount}.
     *
     * @throws IllegalStateException if the directory is missing or a file is malformed
     */
    Map<String, Object> importPrices();
}
