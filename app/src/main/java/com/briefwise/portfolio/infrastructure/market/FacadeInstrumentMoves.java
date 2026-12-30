package com.briefwise.portfolio.infrastructure.market;

import com.briefwise.market.MarketFacade;
import com.briefwise.market.MarketFacade.DailyMoveView;
import com.briefwise.portfolio.domain.model.InstrumentMove;
import com.briefwise.portfolio.domain.port.InstrumentMoves;
import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Daily moves from {@code market}, only through its facade. */
@Component
class FacadeInstrumentMoves implements InstrumentMoves {

    private static final Logger log = LoggerFactory.getLogger(FacadeInstrumentMoves.class);

    private final MarketFacade market;

    FacadeInstrumentMoves(MarketFacade market) {
        this.market = market;
    }

    @Override
    public Optional<InstrumentMove> latest(Ticker ticker) {
        try {
            DailyMoveView m = market.getDailyMove(ticker);
            return Optional.of(new InstrumentMove(m.ticker(), m.date(), m.close(), m.previousClose(),
                    m.changePercent()));
        } catch (ResourceNotFoundException e) {
            // Fail soft (ADR 0042): an unknown or unpriced holding is shown as unpriced, and said so here.
            log.warn("Held ticker {} has no usable price: {}", ticker.symbol(), e.getMessage());
            return Optional.empty();
        }
    }
}
