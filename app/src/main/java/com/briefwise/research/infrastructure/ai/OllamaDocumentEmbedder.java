package com.briefwise.research.infrastructure.ai;

import com.briefwise.aiops.AiopsFacade;
import com.briefwise.research.domain.model.AccessionNo;
import com.briefwise.research.domain.model.ChunkInput;
import com.briefwise.research.domain.model.EmbeddedDocument;
import com.briefwise.research.domain.model.Embedding;
import com.briefwise.research.domain.port.DocumentEmbedder;
import com.briefwise.research.domain.port.TokenCounter;
import com.briefwise.shared.domain.model.TokenCount;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Live document embeddings from Ollama {@code /api/embed} (ADR 0028), active with
 * {@code briefwise.research.embedding.source=ollama}. Each model input is the document prefix ({@code search_document: }
 * for nomic: the model was trained with a task prefix on each side), the {@code ChunkHeader} and the chunk text.
 *
 * <ul>
 *   <li>{@code truncate: false}: Ollama would otherwise cut an over-long input silently and the vector would miss
 *       its tail. Here such a chunk fails its filing (HTTP 400, not retried).</li>
 *   <li>The model's own token count ({@code prompt_eval_count}) is compared with the jtokkit estimate: if the
 *       largest input of a batch, scaled by that ratio, is over the largest chunk the policy allows (budget plus a
 *       merged tail plus the prefix), a warning is logged.</li>
 *   <li>Every batch passes the budget gate and its {@code TokenCount} goes to
 *       {@code AiopsFacade.checkAndRecordUsage} at cost 0, so a hosted model later is gated without new code.
 *       Ingest calls are not written to {@code ai_generation_log}: the run reports them as metrics (ADR 0028).</li>
 * </ul>
 * The adapter builds its own {@code OllamaApi} so it gets its own timeouts: Spring AI's shared Ollama client has
 * none, and a shorter one would also cut the dev chat model.
 */
@Component
@ConditionalOnProperty(prefix = "briefwise.research.embedding", name = "source", havingValue = "ollama")
class OllamaDocumentEmbedder implements DocumentEmbedder {

    private static final Logger log = LoggerFactory.getLogger(OllamaDocumentEmbedder.class);

    private final OllamaEmbeddingProperties properties;
    private final EmbeddingModel model;
    private final RetryTemplate retry;
    private final AiopsFacade aiops;
    private final TokenCounter tokens;
    private final int maxInputTokens;

    OllamaDocumentEmbedder(OllamaEmbeddingProperties properties, AiopsFacade aiops, TokenCounter tokens,
                           @Value("${briefwise.research.chunking.max-tokens}") int maxTokens,
                           @Value("${briefwise.research.chunking.min-tail-tokens}") int minTailTokens) {
        this.properties = properties;
        this.aiops = aiops;
        this.tokens = tokens;
        // the largest chunk by design: a merged tail, plus the document prefix
        this.maxInputTokens = maxTokens + minTailTokens + tokens.count(properties.documentPrefix());
        aiops.ensureConfigured(properties.feature(), properties.model());
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.ollama().connectTimeout());
        requestFactory.setReadTimeout(properties.ollama().readTimeout());
        OllamaApi api = OllamaApi.builder()
                .baseUrl(properties.ollama().baseUrl())
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        this.model = OllamaEmbeddingModel.builder()
                .ollamaApi(api)
                .options(OllamaEmbeddingOptions.builder()
                        .model(properties.model())
                        .truncate(false)
                        .keepAlive(properties.ollama().keepAlive())
                        .build())
                .modelManagementOptions(ModelManagementOptions.defaults())   // never pulls: README step
                .build();
        this.retry = new RetryTemplate(RetryPolicy.builder()
                .predicate(OllamaDocumentEmbedder::isTransient)
                .maxRetries(properties.ollama().maxRetries())
                .delay(properties.ollama().retryDelay())
                .multiplier(2)
                .build());
    }

    /**
     * 5xx ({@link TransientAiException}), I/O errors and timeouts. A read timeout can surface as a plain
     * {@code RestClientException} ("error while extracting response") around a {@code SocketTimeoutException}, so the
     * cause chain is checked. 4xx ({@code NonTransientAiException}) is never retried.
     */
    private static boolean isTransient(Throwable e) {
        if (e instanceof TransientAiException || e instanceof ResourceAccessException) {
            return true;
        }
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String model() {
        return properties.model();
    }

    @Override
    public EmbeddedDocument embed(AccessionNo accessionNo, List<ChunkInput> chunks) {
        List<Embedding> vectors = new ArrayList<>(chunks.size());
        int modelTokens = 0;
        int batches = 0;
        long nanos = 0;
        int size = properties.ollama().batchSize();
        for (int from = 0; from < chunks.size(); from += size) {
            List<String> inputs = chunks.subList(from, Math.min(from + size, chunks.size())).stream()
                    .map(c -> properties.documentPrefix() + c.headedText())
                    .toList();
            aiops.ensureBudgetAvailable(properties.feature());
            long start = System.nanoTime();
            EmbeddingResponse response = retry.invoke(() -> model.call(new EmbeddingRequest(inputs, null)));
            nanos += System.nanoTime() - start;
            batches++;
            vectors.addAll(vectors(response, inputs.size(), accessionNo));
            int used = promptTokens(response);
            modelTokens += used;
            aiops.checkAndRecordUsage(properties.feature(), properties.model(), new TokenCount(used, 0));
            checkTokenEstimate(inputs, used, accessionNo);
        }
        Duration latency = Duration.ofNanos(nanos);
        log.debug("Embedded {} chunks of {} in {} batches: {} model tokens, {} ms", chunks.size(), accessionNo,
                batches, modelTokens, latency.toMillis());
        return new EmbeddedDocument(vectors, modelTokens, batches, latency);
    }

    private List<Embedding> vectors(EmbeddingResponse response, int expected, AccessionNo accessionNo) {
        if (response == null || response.getResults().size() != expected) {
            throw new IllegalStateException("Ollama returned " + (response == null ? 0 : response.getResults().size())
                    + " embeddings for " + expected + " inputs of " + accessionNo);
        }
        List<Embedding> vectors = new ArrayList<>(expected);
        for (var result : response.getResults()) {
            float[] values = result.getOutput();
            if (values == null || values.length != properties.dimensions()) {
                throw new IllegalStateException("Model " + properties.model() + " returned "
                        + (values == null ? 0 : values.length) + " dimensions, expected " + properties.dimensions()
                        + " (research_chunks.embedding): wrong model configured?");
            }
            vectors.add(new Embedding(values));
        }
        return vectors;
    }

    private static int promptTokens(EmbeddingResponse response) {
        var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        Integer prompt = usage == null ? null : usage.getPromptTokens();
        return prompt == null ? 0 : prompt;
    }

    /** jtokkit is an estimate for this model; warn if the model's count puts the largest chunk over the budget. */
    private void checkTokenEstimate(List<String> inputs, int modelTokens, AccessionNo accessionNo) {
        int estimate = 0;
        int largest = 0;
        for (String input : inputs) {
            int count = tokens.count(input);
            estimate += count;
            largest = Math.max(largest, count);
        }
        if (estimate == 0 || modelTokens == 0) {
            return;
        }
        double ratio = (double) modelTokens / estimate;
        long largestScaled = Math.round(largest * ratio);
        if (largestScaled > maxInputTokens) {
            log.warn("Model {} counted {} tokens where jtokkit estimated {} (x{}) in a batch of {}: its largest "
                            + "chunk is about {} model tokens, over the {} the chunk policy allows (ADR 0027)", properties.model(),
                    modelTokens, estimate, String.format("%.2f", ratio), accessionNo, largestScaled, maxInputTokens);
        }
    }
}
