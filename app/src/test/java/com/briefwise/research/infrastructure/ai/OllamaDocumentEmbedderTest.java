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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.briefwise.aiops.AiopsFacade;
import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.EmbeddedDocument;
import com.briefwise.shared.domain.model.TokenCount;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.NonTransientAiException;

/**
 * The Ollama embedding adapter against WireMock on {@code /api/embed} (ADR 0028): request shape (model, prefix,
 * header, {@code truncate: false}), batching, the budget calls, a wrong dimension, retries on 5xx and timeouts, and
 * no retry on 400 (input over the context window).
 */
class OllamaDocumentEmbedderTest {

    private static final AccessionNo ACCESSION = new AccessionNo("0000320193-26-000026");
    private static final String MODEL = "nomic-embed-text:v1.5";
    private static final String FEATURE = "research-embedding";
    private static final String HEADER = "AAPL 10-K filed 2026-11-03. Item 1A: Risk Factors";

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
    void dimensions_are_sent_only_when_requested() {
        stubEmbeddings(1, 768, 5);

        embedder(16, Duration.ofSeconds(2), 0).embed(ACCESSION, List.of(chunk(0, "Supply chain risk.")));
        embedder(16, Duration.ofSeconds(2), 0, true).embed(ACCESSION, List.of(chunk(0, "Supply chain risk.")));

        wiremock.verify(1, postRequestedFor(urlEqualTo("/api/embed"))
                .withRequestBody(matchingJsonPath("$.dimensions", equalTo("768"))));
        wiremock.verify(2, postRequestedFor(urlEqualTo("/api/embed")));
    }

    @Test
    void embeds_prefixed_headed_text_without_truncation_and_records_the_tokens() {
        stubEmbeddings(2, 768, 42);

        EmbeddedDocument result = embedder(16, Duration.ofSeconds(2), 0)
                .embed(ACCESSION, List.of(chunk(0, "Supply chain risk."), chunk(1, "Currency risk.")));

        assertThat(result.vectors()).hasSize(2).allSatisfy(v -> assertThat(v.dimensions()).isEqualTo(768));
        assertThat(result.tokens()).isEqualTo(42);
        assertThat(result.batches()).isEqualTo(1);
        wiremock.verify(1, postRequestedFor(urlEqualTo("/api/embed"))
                .withRequestBody(matchingJsonPath("$.model", equalTo(MODEL)))
                .withRequestBody(matchingJsonPath("$.truncate", equalTo("false")))
                .withRequestBody(equalToJson("""
                        {"input": ["search_document: %s\\nSupply chain risk.", "search_document: %s\\nCurrency risk."]}"""
                        .formatted(HEADER, HEADER), true, true)));
        verify(aiops).ensureConfigured(FEATURE, MODEL);
        verify(aiops).ensureBudgetAvailable(FEATURE);
        verify(aiops).checkAndRecordUsage(eq(FEATURE), eq(MODEL), eq(new TokenCount(42, 0)));
    }

    @Test
    void chunks_go_in_batches_of_the_configured_size() {
        stubEmbeddings(2, 768, 10);

        assertThatThrownBy(() -> embedder(2, Duration.ofSeconds(2), 0)
                .embed(ACCESSION, List.of(chunk(0, "a."), chunk(1, "b."), chunk(2, "c."))))
                .isInstanceOf(IllegalStateException.class)          // the stub answers 2 vectors for the last 1
                .hasMessageContaining("2 embeddings for 1 inputs");
        wiremock.verify(2, postRequestedFor(urlEqualTo("/api/embed")));
    }

    @Test
    void a_vector_of_another_dimension_stops_the_run() {
        stubEmbeddings(1, 3, 5);

        assertThatThrownBy(() -> embedder(16, Duration.ofSeconds(2), 0).embed(ACCESSION, List.of(chunk(0, "a."))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("returned 3 dimensions, expected 768");
    }

    @Test
    void a_server_error_is_retried() {
        wiremock.stubFor(post("/api/embed").inScenario("flaky").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(500).withBody("{\"error\":\"busy\"}"))
                .willSetStateTo("ok"));
        wiremock.stubFor(post("/api/embed").inScenario("flaky").whenScenarioStateIs("ok")
                .willReturn(json(body(1, 768, 7))));

        EmbeddedDocument result = embedder(16, Duration.ofSeconds(2), 1).embed(ACCESSION, List.of(chunk(0, "a.")));

        assertThat(result.vectors()).hasSize(1);
        wiremock.verify(2, postRequestedFor(urlEqualTo("/api/embed")));
    }

    @Test
    void a_timeout_is_retried_then_fails() {
        wiremock.stubFor(post("/api/embed").willReturn(json(body(1, 768, 7)).withFixedDelay(1_000)));

        assertThatThrownBy(() -> embedder(16, Duration.ofMillis(200), 1).embed(ACCESSION, List.of(chunk(0, "a."))))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(IllegalStateException.class);     // the filing fails, the run goes on
        wiremock.verify(2, postRequestedFor(urlEqualTo("/api/embed")));
    }

    @Test
    void an_input_over_the_context_window_is_not_retried() {
        wiremock.stubFor(post("/api/embed").willReturn(aResponse().withStatus(400)
                .withHeader("Content-Type", "application/json")
                .withBody("{\"error\":\"the input length exceeds the context length\"}")));

        assertThatThrownBy(() -> embedder(16, Duration.ofSeconds(2), 2).embed(ACCESSION, List.of(chunk(0, "a."))))
                .isInstanceOf(NonTransientAiException.class)
                .hasMessageContaining("exceeds the context length");
        wiremock.verify(1, postRequestedFor(urlEqualTo("/api/embed")));
    }

    private OllamaDocumentEmbedder embedder(int batchSize, Duration readTimeout, int maxRetries) {
        return embedder(batchSize, readTimeout, maxRetries, false);
    }

    private OllamaDocumentEmbedder embedder(int batchSize, Duration readTimeout, int maxRetries,
                                            boolean requestDimensions) {
        var properties = new OllamaEmbeddingProperties(MODEL, 768, requestDimensions, "search_document: ", FEATURE,
                new OllamaEmbeddingProperties.Ollama(wiremock.baseUrl(), batchSize, Duration.ofSeconds(1), readTimeout,
                        maxRetries, Duration.ofMillis(10), "5m"));
        return new OllamaDocumentEmbedder(properties, aiops, text -> text.split("\\s+").length, 512, 100);
    }

    private static ChunkInput chunk(int ordinal, String text) {
        return new ChunkInput("1A", ordinal, HEADER, text);
    }

    private void stubEmbeddings(int vectors, int dims, int promptEvalCount) {
        wiremock.stubFor(post("/api/embed").willReturn(json(body(vectors, dims, promptEvalCount))));
    }

    private static ResponseDefinitionBuilder json(String body) {
        return aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body);
    }

    /** An {@code /api/embed} response as Ollama sends it. */
    private static String body(int vectors, int dims, int promptEvalCount) {
        String vector = IntStream.range(0, dims).mapToObj(i -> Float.toString(0.001f * (i % 7 - 3)))
                .collect(Collectors.joining(",", "[", "]"));
        String embeddings = IntStream.range(0, vectors).mapToObj(i -> vector).collect(Collectors.joining(","));
        return """
                {"model":"%s","embeddings":[%s],"total_duration":14143917,"load_duration":1019500,\
                "prompt_eval_count":%d}""".formatted(MODEL, embeddings, promptEvalCount);
    }
}
