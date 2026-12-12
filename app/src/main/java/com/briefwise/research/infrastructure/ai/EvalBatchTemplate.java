package com.briefwise.research.infrastructure.ai;

import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.batches.BatchCreateParams;
import com.anthropic.models.messages.batches.MessageBatchResult;
import com.briefwise.aiops.AiopsFacade;
import com.briefwise.aiops.AiopsFacade.BudgetView;
import com.briefwise.aiops.AiopsFacade.GenerationEntry;
import com.briefwise.aiops.AiopsFacade.ReplayRequest;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.shared.domain.exception.UsageLimitExceededException;
import com.briefwise.shared.domain.model.PricingTier;
import com.briefwise.shared.domain.model.TokenCount;
import com.briefwise.shared.infrastructure.ai.AnthropicBatchRunner;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One answer eval batch (ADR 0040), the flow shared by the answers and the judge, as in the classification eval
 * (ADR 0018): a worst-case estimate (nothing cached, every answer at max tokens) must fit the remaining budget of the
 * eval feature; then submit, wait, cancel after {@code max-wait}, and collect. Every result is recorded in the
 * generation log and the budget at the batch price, errored ones with zero tokens; a failure to record a billed call
 * is logged, never thrown (ADR 0019).
 *
 * @param <R> a request
 * @param <T> the result per request
 */
abstract class EvalBatchTemplate<R, T> {

    /** Conservative characters per token for the estimate (English averages about 4). */
    private static final int CHARS_PER_TOKEN = 3;

    private final Logger log = LoggerFactory.getLogger(getClass());

    final AnthropicBatchRunner batches;
    final AiopsFacade aiops;
    final AnswerEvalBatchProperties properties;

    EvalBatchTemplate(AnthropicBatchRunner batches, AiopsFacade aiops, AnswerEvalBatchProperties properties) {
        this.batches = batches;
        this.aiops = aiops;
        this.properties = properties;
    }

    abstract String model();

    abstract String promptVersion();

    abstract String system();

    abstract int maxTokens();

    abstract OutputConfig outputConfig();

    /** The batch {@code custom_id}: at most 64 characters, letters, digits, {@code _} and {@code -}. */
    abstract String key(R request);

    abstract UUID subject(R request);

    abstract String render(R request);

    /** A usable result. @throws RuntimeException if the output is unusable */
    abstract T parse(R request, String text);

    /** The result with the generation log id of its recorded call; unchanged by default. */
    T withGeneration(T result, Optional<UUID> generationId) {
        return result;
    }

    abstract T unusable(R request, String reason);

    /** The replay key a usable result is recorded under; none by default. */
    Optional<ReplayRequest> replayKey(R request, String data) {
        return Optional.empty();
    }

    final EvalBatch<T> run(String what, List<R> requests) {
        if (requests.isEmpty()) {
            return new EvalBatch.Completed<>("none", model(), promptVersion(), Map.of(), BigDecimal.ZERO);
        }
        Map<String, R> byKey = requests.stream().collect(Collectors.toMap(this::key, Function.identity(),
                (a, b) -> { throw new IllegalArgumentException("duplicate batch key " + key(a)); },
                LinkedHashMap::new));
        Map<String, String> data = new HashMap<>();
        byKey.forEach((k, r) -> data.put(k, render(r)));
        Optional<String> overBudget = budgetProblem(data);
        if (overBudget.isPresent()) {
            return new EvalBatch.Refused<>(overBudget.get());
        }

        String batchId = batches.submit(byKey.entrySet().stream()
                .map(e -> request(e.getKey(), data.get(e.getKey()))).toList());
        log.info("Submitted {} batch {} ({} requests, model {}, prompt {})", what, batchId, requests.size(), model(),
                promptVersion());
        if (!batches.awaitEnd(batchId, properties.maxWait())) {
            return cancelled(what, batchId, byKey, data);
        }
        return collect(what, batchId, byKey, data);
    }

    private EvalBatch<T> cancelled(String what, String batchId, Map<String, R> byKey, Map<String, String> data) {
        if (!batches.cancel(batchId)) {
            return new EvalBatch.Incomplete<>(batchId, what + " batch not ended after " + properties.maxWait()
                    + " and the cancel failed; cancel it in the Console");
        }
        if (!batches.awaitEnd(batchId, properties.cancelWait())) {
            return new EvalBatch.Incomplete<>(batchId, what + " batch cancelled after " + properties.maxWait()
                    + " but not ended after " + properties.cancelWait() + "; billed results are not recorded");
        }
        BigDecimal recorded = collect(what, batchId, byKey, data).costUsd();
        return new EvalBatch.Incomplete<>(batchId, what + " batch cancelled after " + properties.maxWait()
                + "; the finished requests are recorded (" + recorded.stripTrailingZeros().toPlainString()
                + " USD), not scored");
    }

    private Optional<String> budgetProblem(Map<String, String> data) {
        BudgetView budget;
        try {
            budget = aiops.ensureBudgetAvailable(properties.feature());
        } catch (UsageLimitExceededException e) {
            return Optional.of("daily budget for " + properties.feature() + " is used up");
        }
        long inputChars = data.values().stream().mapToLong(d -> system().length() + d.length()).sum();
        TokenCount worstCase = new TokenCount(Math.toIntExact(inputChars / CHARS_PER_TOKEN),
                Math.multiplyExact(data.size(), maxTokens()));
        BigDecimal estimate = aiops.costOf(model(), worstCase, PricingTier.BATCH);
        if (estimate.compareTo(budget.remainingUsd()) > 0) {
            return Optional.of("estimated " + estimate + " USD (worst case) exceeds the remaining "
                    + budget.remainingUsd() + " USD of " + properties.feature());
        }
        log.info("Batch estimate {} USD (worst case, {}), {} USD left today", estimate, model(),
                budget.remainingUsd());
        return Optional.empty();
    }

    private BatchCreateParams.Request request(String key, String data) {
        return BatchCreateParams.Request.builder()
                .customId(key)
                .params(BatchCreateParams.Request.Params.builder()
                        .model(model())
                        .maxTokens(maxTokens())
                        .systemOfTextBlockParams(List.of(TextBlockParam.builder()
                                .text(system())
                                .cacheControl(CacheControlEphemeral.builder().build())
                                .build()))
                        .addUserMessage(data)
                        .outputConfig(outputConfig())
                        .build())
                .build();
    }

    private EvalBatch.Completed<T> collect(String what, String batchId, Map<String, R> byKey,
                                          Map<String, String> data) {
        Map<String, T> results = new HashMap<>();
        BigDecimal[] cost = {BigDecimal.ZERO};
        batches.forEachResult(batchId, response -> {
            R request = byKey.get(response.customId());
            if (request == null) {
                log.warn("{} batch {} returned unknown custom id {}", what, batchId, response.customId());
                return;
            }
            TokenCount tokens = result(request, data.get(response.customId()), response.result(), results);
            cost[0] = cost[0].add(aiops.costOf(model(), tokens, PricingTier.BATCH));
        });
        log.info("{} batch {} ended: {} of {} results, {} USD", what, batchId, results.size(), byKey.size(), cost[0]);
        return new EvalBatch.Completed<>(batchId, model(), promptVersion(), results, cost[0]);
    }

    /** Errored, canceled and expired requests are not billed: recorded with zero tokens and no response. */
    private TokenCount result(R request, String data, MessageBatchResult result, Map<String, T> results) {
        if (!result.isSucceeded()) {
            log.warn("Batch request {} {}", key(request), result.type());
            record(request, data, Optional.empty(), Optional.empty(), new TokenCount(0, 0), Optional.empty());
            results.put(key(request), unusable(request, "batch request " + result.type()));
            return new TokenCount(0, 0);
        }
        Message message = result.asSucceeded().message();
        TokenCount tokens = AnthropicBatchRunner.tokensOf(message.usage());
        String text = AnthropicBatchRunner.text(message);
        Optional<String> responseModel = Optional.of(message.model().asString());
        T parsed;
        try {
            parsed = parse(request, text);
        } catch (RuntimeException e) {
            log.info("Unusable batch result {}: {}", key(request), e.getMessage());
            record(request, data, responseModel, Optional.of(text), tokens, Optional.empty());
            results.put(key(request), unusable(request, "invalid output"));
            return tokens;
        }
        Optional<UUID> generationId = record(request, data, responseModel, Optional.of(text), tokens,
                replayKey(request, data));
        results.put(key(request), withGeneration(parsed, generationId));
        return tokens;
    }

    private Optional<UUID> record(R request, String data, Optional<String> responseModel, Optional<String> response,
                                  TokenCount tokens, Optional<ReplayRequest> replay) {
        try {
            UUID id = aiops.recordGeneration(new GenerationEntry(properties.feature(), model(), responseModel,
                    promptVersion(), system() + LlmResearchAnswerer.LOG_SEPARATOR + data, response, tokens,
                    Duration.ZERO, false, Optional.of(subject(request)), replay), PricingTier.BATCH);
            aiops.checkAndRecordUsage(properties.feature(), model(), tokens, PricingTier.BATCH);
            return Optional.of(id);
        } catch (RuntimeException e) {
            log.error("Could not record batch call {} ({} tokens); the call stays unlogged", key(request), tokens, e);
            return Optional.empty();
        }
    }
}
