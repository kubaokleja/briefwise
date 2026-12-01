package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.NewsPassage;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Duration;
import java.util.List;

/** Outbound port: recent classified news about one company (news context), best first. Never calls an LLM. */
public interface ResearchNews {

    /** At most {@code limit} items published within {@code window} before now; an unknown ticker has none. */
    List<NewsPassage> recentFor(Ticker ticker, Duration window, int limit);
}
