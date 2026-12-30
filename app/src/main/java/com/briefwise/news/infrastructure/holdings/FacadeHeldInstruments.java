package com.briefwise.news.infrastructure.holdings;

import com.briefwise.market.MarketFacade;
import com.briefwise.market.MarketFacade.InstrumentTypeView;
import com.briefwise.news.domain.model.HeldInstrument;
import com.briefwise.news.domain.port.HeldInstruments;
import com.briefwise.portfolio.PortfolioFacade;
import com.briefwise.portfolio.PortfolioFacade.PositionView;
import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Held tickers from {@code portfolio}, their kind from {@code market}; only through the two facades. */
@Component
class FacadeHeldInstruments implements HeldInstruments {

    private static final Logger log = LoggerFactory.getLogger(FacadeHeldInstruments.class);

    private final PortfolioFacade portfolios;
    private final MarketFacade market;

    FacadeHeldInstruments(PortfolioFacade portfolios, MarketFacade market) {
        this.portfolios = portfolios;
        this.market = market;
    }

    /** A held ticker without an instrument is left out with a warning, so one data bug does not stop news ingest. */
    @Override
    public List<HeldInstrument> list() {
        return portfolios.listPortfolios().stream()
                .flatMap(portfolio -> portfolio.positions().stream())
                .map(PositionView::ticker)
                .distinct()
                .sorted(Comparator.comparing(Ticker::symbol))
                .flatMap(ticker -> instrument(ticker).stream())
                .toList();
    }

    private Optional<HeldInstrument> instrument(Ticker ticker) {
        try {
            HeldInstrument.Kind kind = market.getInstrument(ticker).type() == InstrumentTypeView.ETF
                    ? HeldInstrument.Kind.FUND
                    : HeldInstrument.Kind.COMPANY;
            return Optional.of(new HeldInstrument(ticker, kind));
        } catch (ResourceNotFoundException e) {
            log.warn("Held ticker {} is not a known instrument; no news is fetched for it", ticker.symbol());
            return Optional.empty();
        }
    }
}
