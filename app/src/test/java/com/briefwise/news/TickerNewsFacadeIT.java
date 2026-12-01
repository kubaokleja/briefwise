package com.briefwise.news;

import static com.briefwise.news.SummaryFixtures.insertClassified;
import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.AbstractIntegrationTest;
import com.briefwise.news.NewsFacade.RelevanceView;
import com.briefwise.news.NewsFacade.TickerNewsView;
import com.briefwise.news.domain.model.Relevance;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** {@link NewsFacade#getRecentNews} over the real repository (ADR 0038, A2). */
class TickerNewsFacadeIT extends AbstractIntegrationTest {

    private static final Ticker AAPL = new Ticker("AAPL");

    @Autowired
    NewsFacade facade;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM news_portfolio_summaries");
        jdbc.update("DELETE FROM news_outbox");
        jdbc.update("DELETE FROM news_items");
    }

    private void publishedDaysAgo(UUID id, int days) {
        jdbc.update("UPDATE news_items SET published_at = now() - make_interval(days => ?) WHERE id = ?", days, id);
    }

    @Test
    void returns_the_tickers_recent_medium_and_high_news_high_first_then_newest() {
        UUID medium = insertClassified(jdbc, "Apple supplier update", Relevance.MEDIUM, "AAPL");
        UUID olderHigh = insertClassified(jdbc, "Apple misses estimates", Relevance.HIGH, "AAPL", "MSFT");
        publishedDaysAgo(olderHigh, 2);
        UUID tooOld = insertClassified(jdbc, "Apple old news", Relevance.HIGH, "AAPL");
        publishedDaysAgo(tooOld, 9);
        insertClassified(jdbc, "Apple listicle", Relevance.LOW, "AAPL");
        insertClassified(jdbc, "Microsoft news", Relevance.HIGH, "MSFT");

        List<TickerNewsView> news = facade.getRecentNews(AAPL, Duration.ofDays(7), 3);

        assertThat(news).extracting(TickerNewsView::id).containsExactly(olderHigh, medium);
        assertThat(news.getFirst().affectedTickers()).containsExactly(AAPL, new Ticker("MSFT"));
        assertThat(news.getFirst().relevance()).isEqualTo(RelevanceView.HIGH);
        assertThat(news.getFirst().summary()).isNotBlank();
    }

    @Test
    void cuts_to_the_limit() {
        insertClassified(jdbc, "Apple one", Relevance.HIGH, "AAPL");
        insertClassified(jdbc, "Apple two", Relevance.HIGH, "AAPL");

        assertThat(facade.getRecentNews(AAPL, Duration.ofDays(7), 1)).hasSize(1);
    }

    @Test
    void a_ticker_without_news_gets_an_empty_list() {
        assertThat(facade.getRecentNews(new Ticker("ZZZZ"), Duration.ofDays(7), 3)).isEmpty();
    }
}
