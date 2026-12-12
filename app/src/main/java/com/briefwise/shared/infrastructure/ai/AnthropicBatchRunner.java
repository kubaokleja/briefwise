package com.briefwise.shared.infrastructure.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.Usage;
import com.anthropic.models.messages.batches.BatchCreateParams;
import com.anthropic.models.messages.batches.MessageBatch;
import com.anthropic.models.messages.batches.MessageBatchIndividualResponse;
import com.briefwise.shared.domain.model.TokenCount;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The generic part of an eval on the Message Batches API (ADR 0018, 0040): submit, wait, cancel, stream the results.
 * Asynchronous and half price; results usually within minutes, at most 24 h. Each eval adapter builds its own
 * requests, gates its budget, parses and records the results.
 */
public class AnthropicBatchRunner implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(AnthropicBatchRunner.class);

    private final AnthropicClient client;
    private final Duration pollInterval;

    public AnthropicBatchRunner(AnthropicClient client, Duration pollInterval) {
        this.client = client;
        this.pollInterval = pollInterval;
    }

    /** @return the batch id */
    public String submit(List<BatchCreateParams.Request> requests) {
        BatchCreateParams.Builder params = BatchCreateParams.builder();
        requests.forEach(params::addRequest);
        return client.messages().batches().create(params.build()).id();
    }

    /** Polls until the batch has ended. {@code false} if it has not ended within {@code maxWait} (or interrupted). */
    public boolean awaitEnd(String batchId, Duration maxWait) {
        Instant deadline = Instant.now().plus(maxWait);
        try {
            MessageBatch current = client.messages().batches().retrieve(batchId);
            while (!current.processingStatus().equals(MessageBatch.ProcessingStatus.ENDED)) {
                if (!Instant.now().isBefore(deadline)) {
                    log.warn("Batch {} still {} after {}", batchId, current.processingStatus().asString(), maxWait);
                    return false;
                }
                Thread.sleep(pollInterval);
                current = client.messages().batches().retrieve(batchId);
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Asks to cancel a batch: unfinished requests are then not billed, finished ones are. {@code false} if the cancel
     * request failed (logged); the batch must then be cancelled in the Console.
     */
    public boolean cancel(String batchId) {
        try {
            client.messages().batches().cancel(batchId);
            return true;
        } catch (RuntimeException e) {
            log.error("Could not cancel batch {}; cancel it in the Console: {}", batchId, e.toString());
            return false;
        }
    }

    /** Streams every result of an ended batch, in no particular order. */
    public void forEachResult(String batchId, Consumer<MessageBatchIndividualResponse> each) {
        try (StreamResponse<MessageBatchIndividualResponse> results =
                     client.messages().batches().resultsStreaming(batchId)) {
            results.stream().forEach(each);
        }
    }

    /** The text of all text blocks of a message, joined. */
    public static String text(Message message) {
        return message.content().stream().flatMap(block -> block.text().stream())
                .map(TextBlock::text).collect(Collectors.joining());
    }

    public static TokenCount tokensOf(Usage usage) {
        return new TokenCount(Math.toIntExact(usage.inputTokens()), Math.toIntExact(usage.outputTokens()),
                Math.toIntExact(usage.cacheCreationInputTokens().orElse(0L)),
                Math.toIntExact(usage.cacheReadInputTokens().orElse(0L)));
    }

    @Override
    public void close() {
        client.close();
    }
}
