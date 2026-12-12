package com.briefwise.research.infrastructure.web;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The SSE research answer (ADR 0039). {@code timeout}: how long the stream stays open; past it the client gets an
 * {@code error} event (504) while the answer is still built and stored. 90 s covers a 20 s LLM attempt, a re-ask and
 * retries.
 */
@ConfigurationProperties("briefwise.research.stream")
record ResearchStreamProperties(@DefaultValue("90s") Duration timeout) {
}
