package com.briefwise.shared.infrastructure.ai;

import com.briefwise.shared.domain.model.TokenCount;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * Maps the usage of a Spring AI chat response to {@link TokenCount}. Since Spring AI 2.1, {@code getPromptTokens()} is
 * the whole input, cached tokens included; {@link TokenCount#promptTokens()} is the uncached part only, so the cache
 * write and read tokens are taken out here. Without that they would be priced twice, the second time at the full input
 * rate. Providers without prompt caching report no cache tokens.
 */
public final class ChatTokenCounts {

    private ChatTokenCounts() {
    }

    public static TokenCount of(ChatResponse response) {
        if (response == null || response.getMetadata().getUsage() == null) {
            return new TokenCount(0, 0);
        }
        Usage usage = response.getMetadata().getUsage();
        int cacheWrite = intOf(usage.getCacheWriteInputTokens());
        int cacheRead = intOf(usage.getCacheReadInputTokens());
        return new TokenCount(intOf(usage.getPromptTokens()) - cacheWrite - cacheRead,
                intOf(usage.getCompletionTokens()), cacheWrite, cacheRead);
    }

    private static int intOf(Number n) {
        return n == null ? 0 : Math.toIntExact(n.longValue());
    }
}
