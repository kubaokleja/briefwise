package com.briefwise.research.infrastructure.market;

import com.briefwise.market.MarketFacade;
import com.briefwise.market.MarketFacade.DailyMoveView;
import com.briefwise.research.domain.model.SourceContent;
import com.briefwise.research.domain.port.DailyMoves;
import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** The latest daily move from market, as the {@code M1} source of a research answer (ADR 0038). */
@Component
class FacadeDailyMoves implements DailyMoves {

    private final MarketFacade market;

    FacadeDailyMoves(MarketFacade market) {
        this.market = market;
    }

    @Override
    public Optional<SourceContent> latest(Ticker ticker) {
        try {
            DailyMoveView move = market.getDailyMove(ticker);
            return Optional.of(SourceContent.dailyMove(move.ticker(), move.date(), move.close(), move.previousClose(),
                    move.change(), move.changePercent()));
        } catch (ResourceNotFoundException e) {
            return Optional.empty();
        }
    }
}
