package com.briefwise.shared.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.shared.domain.model.TokenCount;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

class ChatTokenCountsTest {

    private static ChatResponse responseWith(DefaultUsage usage) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))),
                ChatResponseMetadata.builder().usage(usage).build());
    }

    @Test
    void cached_tokens_are_taken_out_of_the_prompt_tokens_so_they_are_priced_once() {
        // Spring AI 2.1 reports all input as prompt tokens: 92 uncached + 1,180 read + 20 written.
        DefaultUsage usage = new DefaultUsage(1292, 61, 1353, null, 1180L, 20L);

        assertThat(ChatTokenCounts.of(responseWith(usage))).isEqualTo(new TokenCount(92, 61, 20, 1180));
    }

    @Test
    void a_provider_without_prompt_caching_keeps_its_prompt_tokens() {
        assertThat(ChatTokenCounts.of(responseWith(new DefaultUsage(92, 61)))).isEqualTo(new TokenCount(92, 61));
    }

    @Test
    void no_response_counts_nothing() {
        assertThat(ChatTokenCounts.of(null)).isEqualTo(new TokenCount(0, 0));
    }
}
