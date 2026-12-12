package com.briefwise.research.infrastructure.ai;

import com.briefwise.aiops.AiopsFacade;
import com.briefwise.aiops.AiopsFacade.GenerationEntry;
import com.briefwise.aiops.AiopsFacade.ReplayRequest;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.ClaimDraft;
import com.briefwise.research.domain.port.ResearchAnswerer;
import com.briefwise.shared.domain.exception.ReplayMissException;
import com.briefwise.shared.domain.model.TokenCount;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientAttributes;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Writes the claims of a research answer with the configured chat model (ADR 0038; llm-adapter skill, same shape as
 * the news summarizer). Per attempt: budget gate (live calls only: a call the replay provider will answer costs
 * nothing, so it is not gated), one call with native structured output ({@link AnswerOutput}) and the replay advisor,
 * generation log ({@code subjectId} = answer id), usage. Structurally invalid output gets a re-ask up to
 * {@code max-attempts}; a provider error ends at once. Claims are not checked against the sources here: that is the
 * domain validator's job.
 * <p>
 * The RM is waiting for this answer, so a used-up budget and a replay miss are not deferred: their exceptions go up to
 * the caller (HTTP 429 and 422), and nothing is stored.
 */
@Component
@ConditionalOnExpression(LlmResearchAnswerer.CHAT_MODEL_CONFIGURED)
class LlmResearchAnswerer implements ResearchAnswerer {

    /** Same condition as the news adapters: a chat model is configured ({@code spring.ai.model.chat}). */
    static final String CHAT_MODEL_CONFIGURED = "'${spring.ai.model.chat:none}' != 'none'";

    static final String INVALID_OUTPUT = "INVALID_OUTPUT";
    static final String PROVIDER_ERROR = "PROVIDER_ERROR";

    /** Between the system prompt and the data block in the logged prompt, as in the news adapters. */
    static final String LOG_SEPARATOR = "\n\n---\n\n";

    private static final Logger log = LoggerFactory.getLogger(LlmResearchAnswerer.class);

    private final ChatClient chatClient;
    private final String defaultModel;
    private final AiopsFacade aiops;
    private final ResearchAnswerPrompt prompt;
    private final ResearchAnswerProperties properties;
    private final Supplier<ChatOptions.Builder<?>> callOptions;
    private final BeanOutputConverter<AnswerOutput> converter = new BeanOutputConverter<>(AnswerOutput.class);

    LlmResearchAnswerer(ChatClient.Builder chatClientBuilder, ChatModel chatModel, AiopsFacade aiops,
                        ResearchAnswerPrompt prompt, ResearchAnswerProperties properties,
                        @Qualifier("researchAnswerCallOptions") Supplier<ChatOptions.Builder<?>> callOptions) {
        this.chatClient = chatClientBuilder.build();
        this.defaultModel = chatModel.getOptions().getModel();
        this.aiops = aiops;
        this.prompt = prompt;
        this.properties = properties;
        this.callOptions = callOptions;
        aiops.ensureConfigured(properties.feature(), defaultModel);
    }

    @Override
    public AnswererResult answer(AnswerRequest request) {
        String data = prompt.render(request);
        ReplayRequest replay = new ReplayRequest(properties.feature(), defaultModel, prompt.version(), data);
        String reason = INVALID_OUTPUT;
        for (int attempt = 1; attempt <= properties.maxAttempts(); attempt++) {
            if (!aiops.willReplay(replay)) {
                aiops.ensureBudgetAvailable(properties.feature());
            }
            Attempt result = call(request, data, replay);
            if (result.replayed()) {
                return replayedResult(request, result);
            }
            if (result.claims().isPresent()) {
                Optional<UUID> generationId = record(request, data, replay, result, false);
                return new AnswererResult.Drafted(result.claims().get(), defaultModel, prompt.version(),
                        generationId);
            }
            reason = result.failure();
            boolean giveUp = attempt == properties.maxAttempts() || PROVIDER_ERROR.equals(reason);
            record(request, data, replay, result, giveUp);
            if (giveUp) {
                break;
            }
            log.info("Invalid research answer {} (attempt {}); asking again", request.answerId(), attempt);
        }
        return new AnswererResult.Failed(reason);
    }

    /** Only usable answers are recorded, so an unusable replay means the parser changed: fail, never re-ask. */
    private AnswererResult replayedResult(AnswerRequest request, Attempt result) {
        if (result.claims().isPresent()) {
            return new AnswererResult.Drafted(result.claims().get(), defaultModel, prompt.version(),
                    Optional.empty());
        }
        log.warn("Replayed research answer {} is no longer usable; re-record the fixture", request.answerId());
        return new AnswererResult.Failed(INVALID_OUTPUT);
    }

    private Attempt call(AnswerRequest request, String data, ReplayRequest replay) {
        long start = System.nanoTime();
        ChatResponse response;
        try {
            response = chatClient.prompt()
                    .system(prompt.system())
                    .user(data)
                    .options(callOptions.get())
                    .advisors(a -> a
                            .param(ChatClientAttributes.STRUCTURED_OUTPUT_NATIVE.getKey(), true)
                            .param(ChatClientAttributes.STRUCTURED_OUTPUT_SCHEMA.getKey(), converter.getJsonSchema())
                            .param(ChatClientAttributes.OUTPUT_FORMAT.getKey(), converter.getFormat()))
                    .advisors(aiops.replay(replay))
                    .call()
                    .chatResponse();
        } catch (ReplayMissException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Research answer call {} failed: {}", request.answerId(), e.toString());
            return Attempt.failed(PROVIDER_ERROR, Optional.empty(), Optional.empty(), new TokenCount(0, 0),
                    elapsedSince(start), false);
        }
        Duration latency = elapsedSince(start);
        boolean replayed = aiops.isReplayed(response);
        Optional<String> model = Optional.ofNullable(response).map(r -> r.getMetadata().getModel())
                .filter(m -> !m.isBlank());
        TokenCount tokens = tokensOf(response);
        Optional<String> text = Optional.ofNullable(response).map(ChatResponse::getResult)
                .map(g -> g.getOutput().getText());
        if (text.isEmpty() || text.get().isBlank()) {
            return Attempt.failed(INVALID_OUTPUT, model, text, tokens, latency, replayed);
        }
        try {
            List<ClaimDraft> claims = converter.convert(text.get()).toDrafts(properties.maxClaims());
            return new Attempt(Optional.of(claims), INVALID_OUTPUT, model, text, tokens, latency, replayed);
        } catch (RuntimeException e) {
            log.warn("Unusable research answer {}: {}", request.answerId(), e.getMessage());
            return Attempt.failed(INVALID_OUTPUT, model, text, tokens, latency, replayed);
        }
    }

    /**
     * Every live attempt is logged and counted; only a usable answer carries the replay request (ADR 0015). Priced by
     * the configured model; a failure to record a paid call is logged, never thrown (ADR 0019).
     *
     * @return the log entry, empty if recording failed
     */
    private Optional<UUID> record(AnswerRequest request, String data, ReplayRequest replay, Attempt attempt,
                                  boolean fallback) {
        Optional<ReplayRequest> replayable = attempt.claims().isPresent() ? Optional.of(replay) : Optional.empty();
        try {
            UUID id = aiops.recordGeneration(new GenerationEntry(properties.feature(), defaultModel, attempt.model(),
                    prompt.version(), prompt.system() + LOG_SEPARATOR + data, attempt.response(), attempt.tokens(),
                    attempt.latency(), fallback, Optional.of(request.answerId()), replayable));
            aiops.checkAndRecordUsage(properties.feature(), defaultModel, attempt.tokens());
            return Optional.of(id);
        } catch (RuntimeException e) {
            log.error("Could not record research answer call {} ({} tokens); the call stays unlogged",
                    request.answerId(), attempt.tokens(), e);
            return Optional.empty();
        }
    }

    private static TokenCount tokensOf(ChatResponse response) {
        if (response == null || response.getMetadata().getUsage() == null) {
            return new TokenCount(0, 0);
        }
        Usage usage = response.getMetadata().getUsage();
        return new TokenCount(intOf(usage.getPromptTokens()), intOf(usage.getCompletionTokens()),
                intOf(usage.getCacheWriteInputTokens()), intOf(usage.getCacheReadInputTokens()));
    }

    private static int intOf(Number n) {
        return n == null ? 0 : Math.toIntExact(n.longValue());
    }

    private static Duration elapsedSince(long startNanos) {
        return Duration.ofNanos(System.nanoTime() - startNanos);
    }

    private record Attempt(Optional<List<ClaimDraft>> claims, String failure, Optional<String> model,
                           Optional<String> response, TokenCount tokens, Duration latency, boolean replayed) {

        static Attempt failed(String reason, Optional<String> model, Optional<String> response, TokenCount tokens,
                              Duration latency, boolean replayed) {
            return new Attempt(Optional.empty(), reason, model, response, tokens, latency, replayed);
        }
    }

    @Override
    public void ensureAvailable() {
        aiops.ensureBudgetAvailable(properties.feature());
    }
}
