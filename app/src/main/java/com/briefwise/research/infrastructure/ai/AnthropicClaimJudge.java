package com.briefwise.research.infrastructure.ai;

import com.anthropic.models.messages.OutputConfig;
import com.briefwise.aiops.AiopsFacade;
import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.briefwise.research.domain.port.BatchClaimJudge;
import com.briefwise.shared.infrastructure.ai.AnthropicBatchRunner;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The faithfulness judge on every kept claim, in one Message Batch (ADR 0040). A different, stronger model than the
 * answerer ({@code judge-model}, Sonnet 5.5), against self-preference bias. Native structured output into
 * {@link JudgeOutput}; an unusable output or a failed request is no verdict, never a guess.
 */
@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "anthropic")
class AnthropicClaimJudge extends EvalBatchTemplate<ClaimJudgeRequest, Optional<Judgement>>
        implements BatchClaimJudge {

    private final JudgePrompt prompt;
    private final BeanOutputConverter<JudgeOutput> converter = new BeanOutputConverter<>(JudgeOutput.class,
            JsonMapper.builder().enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS).build());
    private final OutputConfig outputConfig;

    AnthropicClaimJudge(AnthropicBatchRunner batches, AiopsFacade aiops, AnswerEvalBatchProperties properties) {
        super(batches, aiops, properties);
        this.prompt = JudgePrompt.fromClasspath();
        this.outputConfig = AnthropicChatOptions.builder()
                .effort(OutputConfig.Effort.of(properties.judgeEffort()))
                .outputSchema(converter.getJsonSchema())
                .build()
                .getOutputConfig();
        aiops.ensureConfigured(properties.feature(), properties.judgeModel());
    }

    @Override
    public EvalBatch<Optional<Judgement>> judgeAll(List<ClaimJudgeRequest> requests) {
        EvalBatch<Optional<Judgement>> outcome = run("judge", requests);
        if (!(outcome instanceof EvalBatch.Completed<Optional<Judgement>> c)) {
            return outcome;
        }
        Map<String, Optional<Judgement>> byClaim = new HashMap<>();
        requests.forEach(r -> {
            Optional<Judgement> judged = c.results().get(key(r));
            if (judged != null) {
                byClaim.put(r.key(), judged);
            }
        });
        return new EvalBatch.Completed<>(c.batchId(), c.model(), c.promptVersion(), byClaim, c.costUsd());
    }

    @Override
    String model() {
        return properties.judgeModel();
    }

    @Override
    String promptVersion() {
        return prompt.version();
    }

    @Override
    String system() {
        return prompt.system();
    }

    @Override
    int maxTokens() {
        return properties.judgeMaxTokens();
    }

    @Override
    OutputConfig outputConfig() {
        return outputConfig;
    }

    /** Claim keys ({@code aapl-01#0}) contain {@code #}; the custom id allows letters, digits, {@code _}, {@code -}. */
    @Override
    String key(ClaimJudgeRequest request) {
        return UUID.nameUUIDFromBytes(request.key().getBytes(StandardCharsets.UTF_8)).toString();
    }

    @Override
    UUID subject(ClaimJudgeRequest request) {
        return request.answerId();
    }

    @Override
    String render(ClaimJudgeRequest request) {
        return prompt.render(request);
    }

    @Override
    Optional<Judgement> parse(ClaimJudgeRequest request, String text) {
        return Optional.of(converter.convert(text).toJudgement());
    }

    @Override
    Optional<Judgement> unusable(ClaimJudgeRequest request, String reason) {
        return Optional.empty();
    }
}
