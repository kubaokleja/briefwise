package com.briefwise.research.infrastructure.ai;

import com.anthropic.models.messages.OutputConfig;
import java.util.function.Supplier;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wiring for the LLM answerer (llm-adapter skill). The per-call options are the only provider-specific part: Anthropic
 * gets {@code effort}, every provider an explicit {@code maxTokens}. Model, timeout, retries and caching
 * ({@code SYSTEM_ONLY}, ADR 0038) are in {@code application.yml}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression(LlmResearchAnswerer.CHAT_MODEL_CONFIGURED)
class ResearchAnswerConfig {

    @Bean
    ResearchAnswerPrompt researchAnswerPrompt() {
        return ResearchAnswerPrompt.fromClasspath();
    }

    @Bean
    Supplier<ChatOptions.Builder<?>> researchAnswerCallOptions(ChatModel chatModel,
                                                                ResearchAnswerProperties properties) {
        if (chatModel instanceof AnthropicChatModel) {
            OutputConfig.Effort effort = OutputConfig.Effort.of(properties.effort());
            return () -> AnthropicChatOptions.builder().maxTokens(properties.maxTokens()).effort(effort);
        }
        return () -> ChatOptions.builder().maxTokens(properties.maxTokens());
    }
}
