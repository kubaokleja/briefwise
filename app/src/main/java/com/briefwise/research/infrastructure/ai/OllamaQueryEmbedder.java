package com.briefwise.research.infrastructure.ai;

import com.briefwise.aiops.AiopsFacade;
import com.briefwise.aiops.AiopsFacade.GenerationEntry;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.model.QueryEmbeddingKey;
import com.briefwise.research.domain.port.QueryEmbedder;
import com.briefwise.shared.domain.model.TokenCount;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Component;

/**
 * Live query embeddings from Ollama (ADR 0028), active with {@code briefwise.research.embedding.provider=ollama}.
 * The input is the query prefix plus the normalised query ({@code search_query: } for nomic: documents were embedded
 * with {@code search_document: }, and the pair puts a question near the passages that answer it). The query is
 * normalised as the replay key is, so a recorded vector is exactly what the live call would have embedded.
 * <p>
 * Unlike ingest batches, every query call is a user-facing call: it passes the budget gate, its {@code TokenCount}
 * goes to {@code checkAndRecordUsage} (cost 0 locally) and it is written to {@code ai_generation_log} with
 * {@code prompt_version} naming the prefix. The response column holds the dimension count, not the vector.
 */
@Component
@ConditionalOnProperty(prefix = "briefwise.research.embedding", name = "provider", havingValue = "ollama",
        matchIfMissing = true)
class OllamaQueryEmbedder implements QueryEmbedder {

    private final QueryEmbeddingProperties properties;
    private final AiopsFacade aiops;
    private final EmbeddingModel model;
    private final RetryTemplate retry;
    private final String promptVersion;

    OllamaQueryEmbedder(OllamaEmbeddingProperties ollama, QueryEmbeddingProperties properties, AiopsFacade aiops) {
        this.properties = properties;
        this.aiops = aiops;
        this.promptVersion = QueryEmbeddingKey.promptVersion(properties.queryPrefix());
        aiops.ensureConfigured(properties.queryFeature(), properties.model());
        this.model = OllamaEmbeddingClients.model(ollama);
        this.retry = OllamaEmbeddingClients.retry(ollama);
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public String prefix() {
        return properties.queryPrefix();
    }

    @Override
    public boolean live() {
        return true;
    }

    @Override
    public Embedding embed(String query) {
        String normalised = QueryEmbeddingKey.normalize(query);
        if (normalised.isEmpty()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        String feature = properties.queryFeature();
        aiops.ensureBudgetAvailable(feature);
        long start = System.nanoTime();
        EmbeddingResponse response;
        try {
            response = retry.invoke(() -> model.call(
                    new EmbeddingRequest(List.of(properties.queryPrefix() + normalised), null)));
        } catch (RuntimeException e) {
            log(normalised, Optional.empty(), new TokenCount(0, 0), start);
            throw e;
        }
        Embedding vector = vector(response);
        TokenCount tokens = new TokenCount(promptTokens(response), 0);
        aiops.checkAndRecordUsage(feature, properties.model(), tokens);
        log(normalised, Optional.of(vector.dimensions() + " dimensions"), tokens, start);
        return vector;
    }

    private void log(String query, Optional<String> response, TokenCount tokens, long start) {
        aiops.recordGeneration(new GenerationEntry(properties.queryFeature(), properties.model(), Optional.empty(),
                promptVersion, query, response, tokens, Duration.ofNanos(System.nanoTime() - start), false,
                Optional.empty(), Optional.empty()));
    }

    private Embedding vector(EmbeddingResponse response) {
        if (response == null || response.getResults().size() != 1) {
            throw new IllegalStateException("Ollama returned " + (response == null ? 0 : response.getResults().size())
                    + " embeddings for one query");
        }
        float[] values = response.getResults().getFirst().getOutput();
        if (values == null || values.length != properties.dimensions()) {
            throw new IllegalStateException("Model " + properties.model() + " returned "
                    + (values == null ? 0 : values.length) + " dimensions, expected " + properties.dimensions()
                    + " (research_chunks.embedding): wrong model configured?");
        }
        return new Embedding(values);
    }

    private static int promptTokens(EmbeddingResponse response) {
        var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        Integer prompt = usage == null ? null : usage.getPromptTokens();
        return prompt == null ? 0 : prompt;
    }

    @Override
    public void ensureAvailable() {
        aiops.ensureBudgetAvailable(properties.queryFeature());
    }
}
