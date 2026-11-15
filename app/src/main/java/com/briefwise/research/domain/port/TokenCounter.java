package com.briefwise.research.domain.port;

/**
 * Outbound port: how many tokens a text has (ADR 0027: jtokkit {@code cl100k_base}). An estimate for the embedding
 * model, whose own tokenizer differs; the Ollama adapter compares it with the count the model reports.
 */
public interface TokenCounter {

    int count(String text);
}
