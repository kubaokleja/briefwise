package com.briefwise.research.infrastructure.ai;

import com.anthropic.models.messages.OutputConfig;
import com.briefwise.aiops.AiopsFacade;
import com.briefwise.aiops.AiopsFacade.ReplayRequest;
import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.port.BatchAnswerer;
import com.briefwise.shared.infrastructure.ai.AnthropicBatchRunner;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * The answer eval's answers in one Message Batch (ADR 0040): what {@link LlmResearchAnswerer} sends in production
 * (same system prompt as a cached prefix, same rendered data block, same schema, model, max tokens and effort), but no
 * re-ask. A usable answer is recorded under the production replay key, so a local re-run can replay it.
 */
@Component
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "anthropic")
class AnthropicBatchAnswerer extends EvalBatchTemplate<AnswerRequest, AnswererResult> implements BatchAnswerer {

    private final String model;
    private final ResearchAnswerPrompt prompt;
    private final ResearchAnswerProperties answer;
    private final BeanOutputConverter<AnswerOutput> converter = new BeanOutputConverter<>(AnswerOutput.class);
    private final OutputConfig outputConfig;

    AnthropicBatchAnswerer(AnthropicBatchRunner batches, ChatModel chatModel, AiopsFacade aiops,
                           ResearchAnswerPrompt prompt, ResearchAnswerProperties answer,
                           AnswerEvalBatchProperties properties) {
        super(batches, aiops, properties);
        this.model = chatModel.getOptions().getModel();
        this.prompt = prompt;
        this.answer = answer;
        this.outputConfig = AnthropicChatOptions.builder()
                .effort(OutputConfig.Effort.of(answer.effort()))
                .outputSchema(converter.getJsonSchema())
                .build()
                .getOutputConfig();
        aiops.ensureConfigured(properties.feature(), model);
    }

    @Override
    public EvalBatch<AnswererResult> answerAll(List<AnswerRequest> requests) {
        return run("answer", requests);
    }

    @Override
    String model() {
        return model;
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
        return answer.maxTokens();
    }

    @Override
    OutputConfig outputConfig() {
        return outputConfig;
    }

    @Override
    String key(AnswerRequest request) {
        return request.answerId().toString();
    }

    @Override
    UUID subject(AnswerRequest request) {
        return request.answerId();
    }

    @Override
    String render(AnswerRequest request) {
        return prompt.render(request);
    }

    @Override
    AnswererResult parse(AnswerRequest request, String text) {
        return new AnswererResult.Drafted(converter.convert(text).toDrafts(answer.maxClaims()), model,
                prompt.version(), Optional.empty());
    }

    @Override
    AnswererResult withGeneration(AnswererResult result, Optional<UUID> generationId) {
        return result instanceof AnswererResult.Drafted d
                ? new AnswererResult.Drafted(d.claims(), d.model(), d.promptVersion(), generationId) : result;
    }

    @Override
    AnswererResult unusable(AnswerRequest request, String reason) {
        return new AnswererResult.Failed(reason);
    }

    /** The production key ({@code research-answer}), not the eval feature: the same input replays the same answer. */
    @Override
    Optional<ReplayRequest> replayKey(AnswerRequest request, String data) {
        return Optional.of(new ReplayRequest(answer.feature(), model, prompt.version(), data));
    }
}
