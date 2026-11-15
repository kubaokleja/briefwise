package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.port.TokenCounter;
import com.knuddels.jtokkit.Encodings;
import com.knuddels.jtokkit.api.Encoding;
import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.stereotype.Component;

/**
 * Counts tokens with jtokkit's {@code cl100k_base} (ADR 0027). A token is the unit a model reads: a common word is one
 * token, a rare word or a number several. {@code nomic-embed-text} uses its own BERT-style tokenizer, so this is an
 * estimate; the Ollama adapter compares it with the model's own count. "Ordinary" counting reads special-token text
 * such as {@code <|endoftext|>} in a filing as plain text instead of failing.
 */
@Component
class JtokkitTokenCounter implements TokenCounter {

    private final Encoding encoding = Encodings.newDefaultEncodingRegistry().getEncoding(EncodingType.CL100K_BASE);

    @Override
    public int count(String text) {
        return encoding.countTokensOrdinary(text);
    }
}
