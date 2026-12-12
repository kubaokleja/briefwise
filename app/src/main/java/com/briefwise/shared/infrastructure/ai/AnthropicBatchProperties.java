package com.briefwise.shared.infrastructure.ai;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Message Batches connection settings shared by every eval (ADR 0018, 0040). How long one eval waits and which budget
 * it spends stay with that eval's own properties.
 *
 * @param pollInterval   time between two status checks of a running batch
 * @param requestTimeout per HTTP request to the batch endpoints (not the batch itself)
 */
@Validated
@ConfigurationProperties("briefwise.llm.batch")
record AnthropicBatchProperties(@DefaultValue("30s") @NotNull Duration pollInterval,
                                @DefaultValue("60s") @NotNull Duration requestTimeout) {
}
