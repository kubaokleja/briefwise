package com.briefwise.research.infrastructure.ai;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.briefwise.aiops.AiopsFacade;
import com.briefwise.aiops.AiopsFacade.GenerationEntry;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.shared.domain.exception.UsageLimitExceededException;
import com.briefwise.shared.domain.model.TokenCount;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The live query embedder against WireMock on {@code /api/embed} (ADR 0028): prefix + normalised query, budget gate
 * and usage, one generation-log row per call (also on failure), wrong dimension, timeout, budget used up.
 */
class OllamaQueryEmbedderTest {

    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final String FEATURE = "research-query";

    private final WireMockServer wiremock = new WireMockServer(WireMockConfiguration.options().dynamicPort());
    private final AiopsFacade aiops = mock();

    @BeforeEach
    void start() {
        wiremock.start();
    }

    @AfterEach
    void stop() {
        wiremock.stop();
    }

    @Test
    void embeds_the_prefixed_normalised_query_and_logs_the_call() {
        stub(json(body(768, 9)));

        Embedding vector = embedder(Duration.ofSeconds(2)).embed("  Why is   JPM down? ");

        assertThat(vector.dimensions()).isEqualTo(768);
        wiremock.verify(1, postRequestedFor(urlEqualTo("/api/embed"))
                .withRequestBody(matchingJsonPath("$.model", equalTo(MODEL)))
                .withRequestBody(matchingJsonPath("$.truncate", equalTo("false")))
                .withRequestBody(equalToJson("{\"input\": [\"search_query: Why is JPM down?\"]}", true, true)));
        verify(aiops).ensureConfigured(FEATURE, MODEL);
        verify(aiops).ensureBudgetAvailable(FEATURE);
        verify(aiops).checkAndRecordUsage(eq(FEATURE), eq(MODEL), eq(new TokenCount(9, 0)));
        GenerationEntry entry = loggedEntry();
        assertThat(entry.feature()).isEqualTo(FEATURE);
        assertThat(entry.promptVersion()).isEqualTo("search_query:");
        assertThat(entry.prompt()).isEqualTo("Why is JPM down?");
        assertThat(entry.response()).contains("768 dimensions");
        assertThat(entry.tokens()).isEqualTo(new TokenCount(9, 0));
    }

    @Test
    void a_vector_of_another_dimension_fails() {
        stub(json(body(3, 1)));

        assertThatThrownBy(() -> embedder(Duration.ofSeconds(2)).embed("q"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("returned 3 dimensions, expected 768");
    }

    @Test
    void a_timeout_fails_after_the_retry_and_is_still_logged() {
        stub(json(body(768, 1)).withFixedDelay(1_000));

        assertThatThrownBy(() -> embedder(Duration.ofMillis(200)).embed("q"))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(IllegalStateException.class);
        wiremock.verify(2, postRequestedFor(urlEqualTo("/api/embed")));
        assertThat(loggedEntry().response()).isEmpty();
        verify(aiops, never()).checkAndRecordUsage(any(), any(), any());
    }

    @Test
    void a_used_up_budget_stops_before_the_model_call() {
        doThrow(new UsageLimitExceededException(FEATURE, BigDecimal.ONE, BigDecimal.ONE))
                .when(aiops).ensureBudgetAvailable(FEATURE);

        assertThatThrownBy(() -> embedder(Duration.ofSeconds(2)).embed("q"))
                .isInstanceOf(UsageLimitExceededException.class);
        wiremock.verify(0, postRequestedFor(urlEqualTo("/api/embed")));
    }

    @Test
    void a_blank_query_is_rejected_without_a_call() {
        assertThatThrownBy(() -> embedder(Duration.ofSeconds(2)).embed("  \n "))
                .isInstanceOf(IllegalArgumentException.class);
        verify(aiops, never()).ensureBudgetAvailable(any());
    }

    private GenerationEntry loggedEntry() {
        ArgumentCaptor<GenerationEntry> captor = ArgumentCaptor.forClass(GenerationEntry.class);
        verify(aiops).recordGeneration(captor.capture());
        GenerationEntry entry = captor.getValue();
        assertThat(entry.subjectId()).isEqualTo(Optional.empty());
        return entry;
    }

    private OllamaQueryEmbedder embedder(Duration readTimeout) {
        var ollama = new OllamaEmbeddingProperties(MODEL, 768, false, "search_document: ", "research-embedding",
                new OllamaEmbeddingProperties.Ollama(wiremock.baseUrl(), 16, Duration.ofSeconds(1), readTimeout, 1,
                        Duration.ofMillis(10), "5m"));
        var query = new QueryEmbeddingProperties(MODEL, 768, "search_query: ", "ollama", FEATURE, "unused");
        return new OllamaQueryEmbedder(ollama, query, aiops);
    }

    private void stub(ResponseDefinitionBuilder response) {
        wiremock.stubFor(post("/api/embed").willReturn(response));
    }

    private static ResponseDefinitionBuilder json(String body) {
        return aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body);
    }

    private static String body(int dims, int promptEvalCount) {
        String vector = IntStream.range(0, dims).mapToObj(i -> Float.toString(0.001f * (i % 5 - 2)))
                .collect(Collectors.joining(",", "[", "]"));
        return """
                {"model":"%s","embeddings":[%s],"prompt_eval_count":%d}""".formatted(MODEL, vector, promptEvalCount);
    }
}
