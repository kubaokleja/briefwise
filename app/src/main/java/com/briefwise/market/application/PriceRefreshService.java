package com.briefwise.market.application;

import com.briefwise.market.domain.model.DailyPrice;
import com.briefwise.market.domain.model.HistoryCheck;
import com.briefwise.market.domain.model.Instrument;
import com.briefwise.market.domain.model.RefreshSummary;
import com.briefwise.market.domain.port.InstrumentRepository;
import com.briefwise.market.domain.port.PriceRefresh;
import com.briefwise.market.domain.port.PriceRepository;
import com.briefwise.market.domain.port.PriceRepository.Upsert;
import com.briefwise.market.domain.port.PriceSnapshotSource;
import com.briefwise.shared.domain.model.Ticker;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** One transaction per ticker (in the repository): a rejected or failed ticker does not undo the others. */
@Service
class PriceRefreshService implements PriceRefresh {

    private static final LocalDate BEGINNING = LocalDate.of(1900, 1, 1);
    private static final LocalDate END = LocalDate.of(9999, 12, 31);

    private final PriceSnapshotSource source;
    private final InstrumentRepository instruments;
    private final PriceRepository prices;

    PriceRefreshService(PriceSnapshotSource source, InstrumentRepository instruments, PriceRepository prices) {
        this.source = source;
        this.instruments = instruments;
        this.prices = prices;
    }

    @Override
    public RefreshSummary refresh() {
        int rowsRead = 0;
        int inserted = 0;
        int updated = 0;
        List<Ticker> unknown = new ArrayList<>();
        List<RefreshSummary.Rejection> rejected = new ArrayList<>();
        Map<Ticker, List<DailyPrice>> snapshot = source.read();
        for (Map.Entry<Ticker, List<DailyPrice>> entry : snapshot.entrySet()) {
            rowsRead += entry.getValue().size();
            Optional<Instrument> instrument = instruments.findByTicker(entry.getKey());
            if (instrument.isEmpty()) {
                unknown.add(entry.getKey());
                continue;
            }
            Optional<String> problem = HistoryCheck.missing(
                    prices.findBetween(instrument.get().id(), BEGINNING, END), entry.getValue());
            if (problem.isPresent()) {
                rejected.add(new RefreshSummary.Rejection(entry.getKey(), problem.get()));
                continue;
            }
            Upsert result = prices.upsert(instrument.get().id(), entry.getValue());
            inserted += result.inserted();
            updated += result.updated();
        }
        return new RefreshSummary(snapshot.size(), rowsRead, inserted, updated, unknown, rejected);
    }
}
