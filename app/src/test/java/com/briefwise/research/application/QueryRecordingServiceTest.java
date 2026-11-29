package com.briefwise.research.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.QueryEmbeddingKey;
import com.briefwise.research.domain.model.QueryRecordingSummary;
import com.briefwise.research.domain.model.RagGoldenCase;
import com.briefwise.research.domain.model.RagGoldenCase.Anchor;
import com.briefwise.research.domain.model.RagGoldenCase.Kind;
import com.briefwise.research.domain.model.RecordedQueryEmbedding;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.research.domain.port.QueryEmbeddingFixtures;
import com.briefwise.research.domain.port.RagGoldenSet;
import com.briefwise.shared.domain.model.Ticker;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class QueryRecordingServiceTest {

    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final String PREFIX = "search_query: ";
    private static final Embedding OLD = new Embedding(new float[] {1f, 0f});
    private static final Embedding NEW = new Embedding(new float[] {0f, 1f});

    private final RagGoldenSet golden = mock();
    private final QueryEmbedder embedder = mock();
    private final QueryEmbeddingFixtures fixtures = mock();
    private final QueryRecordingService service = new QueryRecordingService(golden, embedder, fixtures);

    @BeforeEach
    void setUp() {
        when(embedder.model()).thenReturn(MODEL);
        when(embedder.prefix()).thenReturn(PREFIX);
        when(embedder.live()).thenReturn(true);
        when(embedder.embed(anyString())).thenReturn(NEW);
    }

    @Test
    void only_new_questions_are_embedded_and_obsolete_ones_dropped_in_golden_order() {
        when(golden.load()).thenReturn(List.of(answerable("a", "Recorded question?"),
                answerable("b", "New question?"), unanswerable("c", "Recorded question?")));
        RecordedQueryEmbedding kept = RecordedQueryEmbedding.of(MODEL, PREFIX, "Recorded question?", OLD);
        RecordedQueryEmbedding obsolete = RecordedQueryEmbedding.of(MODEL, PREFIX, "Removed question?", OLD);
        when(fixtures.read(MODEL)).thenReturn(Map.of(kept.key(), kept, obsolete.key(), obsolete));

        QueryRecordingSummary summary = service.recordGoldenQueries();

        assertThat(summary).isEqualTo(new QueryRecordingSummary(MODEL, PREFIX, 3, 1, 1, 1));
        verify(embedder, times(1)).embed("New question?");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<RecordedQueryEmbedding>> written = ArgumentCaptor.forClass(List.class);
        verify(fixtures).write(eq(MODEL), written.capture());
        assertThat(written.getValue()).extracting(RecordedQueryEmbedding::query)
                .containsExactly("Recorded question?", "New question?");
        assertThat(written.getValue().getFirst().vector()).isEqualTo(OLD);      // never re-embedded
        assertThat(written.getValue().get(1).key())
                .isEqualTo(QueryEmbeddingKey.of(MODEL, PREFIX, "New question?"));
    }

    @Test
    void a_replay_embedder_cannot_record() {
        when(embedder.live()).thenReturn(false);

        assertThatThrownBy(service::recordGoldenQueries)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("provider=ollama");
        verify(fixtures, never()).write(any(), any());
    }

    private static RagGoldenCase answerable(String id, String question) {
        return new RagGoldenCase(id, question, Kind.ANSWERABLE, Set.of(new Ticker("AAPL")),
                List.of(new Anchor(new AccessionNo("0000320193-26-000026"), "7", "some span of the section")));
    }

    private static RagGoldenCase unanswerable(String id, String question) {
        return new RagGoldenCase(id, question, Kind.UNANSWERABLE, Set.of(), List.of());
    }
}
