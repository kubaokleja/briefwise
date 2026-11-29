package com.briefwise.research.infrastructure.ai;

import java.io.IOException;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * Builds the Ollama embedding client the document and query embedders share (ADR 0028): an own {@code OllamaApi}
 * with its own timeouts (Spring AI's shared Ollama client has none, and a shorter one would also cut the dev chat
 * model), {@code truncate: false} (an over-long input fails instead of losing its tail silently), never pulling a
 * model (README step), and retries on transient errors only (ADR 0005).
 */
final class OllamaEmbeddingClients {

    private OllamaEmbeddingClients() {
    }

    static EmbeddingModel model(OllamaEmbeddingProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.ollama().connectTimeout());
        requestFactory.setReadTimeout(properties.ollama().readTimeout());
        OllamaApi api = OllamaApi.builder()
                .baseUrl(properties.ollama().baseUrl())
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        OllamaEmbeddingOptions.Builder options = OllamaEmbeddingOptions.builder()
                .model(properties.model())
                .truncate(false)
                .keepAlive(properties.ollama().keepAlive());
        if (properties.requestDimensions()) {
            options.dimensions(properties.dimensions());   // Matryoshka cut of a longer native vector
        }
        return OllamaEmbeddingModel.builder()
                .ollamaApi(api)
                .options(options.build())
                .modelManagementOptions(ModelManagementOptions.defaults())   // never pulls: README step
                .build();
    }

    static RetryTemplate retry(OllamaEmbeddingProperties properties) {
        return new RetryTemplate(RetryPolicy.builder()
                .predicate(OllamaEmbeddingClients::isTransient)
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
    static boolean isTransient(Throwable e) {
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
}
