package com.briefwise.news.application;

import static com.briefwise.news.SummaryFixtures.NOW;
import static com.briefwise.news.SummaryFixtures.classified;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.briefwise.news.domain.model.ClassifiedNews;
import com.briefwise.news.domain.model.Relevance;
import com.briefwise.news.domain.port.NewsRepository;
import com.briefwise.shared.domain.model.Ticker;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TickerNewsServiceTest {

    private static final Ticker AAPL = new Ticker("AAPL");

    private final NewsRepository repository = mock(NewsRepository.class);
    private final TickerNewsService service = new TickerNewsService(repository, Clock.fixed(NOW, ZoneOffset.UTC));

    private static ClassifiedNews published(String headline, Relevance relevance, Duration ago) {
        ClassifiedNews n = classified(headline, relevance, NOW, "AAPL");
        return new ClassifiedNews(n.id(), n.headline(), n.summary(), n.url(), n.source(), NOW.minus(ago),
                n.classifiedAt(), n.affectedTickers(), n.sentiment(), n.relevance(), n.eventType(), n.rationale());
    }

    @Test
    void asks_for_the_ticker_within_the_window_without_low_relevance() {
        when(repository.findClassified(anySet(), any(), anySet(), anyInt())).thenReturn(List.of());

        service.recentFor(AAPL, Duration.ofDays(7), 3);

        verify(repository).findClassified(Set.of(AAPL), NOW.minus(Duration.ofDays(7)),
                Set.of(Relevance.MEDIUM, Relevance.HIGH), TickerNewsService.CANDIDATE_LIMIT);
    }

    @Test
    void orders_high_first_then_newest_and_cuts_to_the_limit() {
        ClassifiedNews oldHigh = published("Old high", Relevance.HIGH, Duration.ofDays(3));
        ClassifiedNews newHigh = published("New high", Relevance.HIGH, Duration.ofHours(2));
        ClassifiedNews newestMedium = published("Newest medium", Relevance.MEDIUM, Duration.ofHours(1));
        ClassifiedNews oldMedium = published("Old medium", Relevance.MEDIUM, Duration.ofDays(5));
        when(repository.findClassified(anySet(), any(), anySet(), anyInt()))
                .thenReturn(List.of(oldMedium, newestMedium, oldHigh, newHigh));

        assertThat(service.recentFor(AAPL, Duration.ofDays(7), 3))
                .containsExactly(newHigh, oldHigh, newestMedium);
    }

    @Test
    void rejects_a_limit_or_window_out_of_range_without_a_query() {
        assertThatThrownBy(() -> service.recentFor(AAPL, Duration.ofDays(7), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recentFor(AAPL, Duration.ofDays(7), 11))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recentFor(AAPL, Duration.ZERO, 3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recentFor(AAPL, Duration.ofDays(31), 3))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }
}
