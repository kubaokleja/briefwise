package com.briefwise.research.infrastructure.news;

import com.briefwise.news.NewsFacade;
import com.briefwise.research.domain.model.NewsPassage;
import com.briefwise.research.domain.port.ResearchNews;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Recent classified news for one ticker from the news context (ADR 0038): MEDIUM and HIGH, HIGH first, newest. */
@Component
class FacadeResearchNews implements ResearchNews {

    private final NewsFacade news;

    FacadeResearchNews(NewsFacade news) {
        this.news = news;
    }

    @Override
    public List<NewsPassage> recentFor(Ticker ticker, Duration window, int limit) {
        return news.getRecentNews(ticker, window, limit).stream()
                .map(n -> new NewsPassage(n.id(), ticker, n.headline(), n.summary(), n.source(), n.publishedAt(),
                        Optional.ofNullable(n.url()).filter(u -> !u.isBlank())))
                .toList();
    }
}
