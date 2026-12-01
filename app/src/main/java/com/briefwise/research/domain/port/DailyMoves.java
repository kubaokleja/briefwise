package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.SourceContent;
import com.briefwise.shared.domain.model.Ticker;
import java.util.Optional;

/** Outbound port: the latest daily move of an instrument (market context) as a citable source. */
public interface DailyMoves {

    /** Empty if the ticker is unknown or has fewer than two stored closes. */
    Optional<SourceContent> latest(Ticker ticker);
}
