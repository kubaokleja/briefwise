package com.briefwise.research.infrastructure.market;

import com.briefwise.market.MarketFacade;
import com.briefwise.market.MarketFacade.InstrumentTypeView;
import com.briefwise.market.MarketFacade.InstrumentView;
import com.briefwise.portfolio.PortfolioFacade;
import com.briefwise.portfolio.PortfolioFacade.PositionView;
import com.briefwise.research.domain.model.Cik;
import com.briefwise.research.domain.model.Company;
import com.briefwise.research.domain.port.Companies;
import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Instruments and their CIK from market (ADR 0026), the held set from the portfolios at run time (ADR 0025). */
@Component
class FacadeCompanies implements Companies {

    private static final Logger log = LoggerFactory.getLogger(FacadeCompanies.class);

    private final MarketFacade market;
    private final PortfolioFacade portfolios;

    FacadeCompanies(MarketFacade market, PortfolioFacade portfolios) {
        this.market = market;
        this.portfolios = portfolios;
    }

    @Override
    public Company get(Ticker ticker) {
        InstrumentView instrument = market.getInstrument(ticker);
        return new Company(instrument.ticker(),
                instrument.type() == InstrumentTypeView.ETF ? Company.Kind.FUND : Company.Kind.COMPANY,
                instrument.cik().map(Cik::new));
    }

    /** A held ticker without an instrument is left out with a warning (ADR 0042). */
    @Override
    public List<Company> held() {
        return portfolios.listPortfolios().stream()
                .flatMap(portfolio -> portfolio.positions().stream())
                .map(PositionView::ticker)
                .distinct()
                .sorted(Comparator.comparing(Ticker::symbol))
                .flatMap(ticker -> known(ticker).stream())
                .toList();
    }

    private Optional<Company> known(Ticker ticker) {
        try {
            return Optional.of(get(ticker));
        } catch (ResourceNotFoundException e) {
            log.warn("Held ticker {} is not a known instrument; no filings are ingested for it", ticker.symbol());
            return Optional.empty();
        }
    }
}
