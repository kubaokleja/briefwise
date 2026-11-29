package com.briefwise;

import static org.assertj.core.api.Assertions.assertThat;

import com.briefwise.research.HashingDocumentEmbedder;
import com.briefwise.research.HashingQueryEmbedder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The {@code job} (and {@code cloud}) profile switches logback to one JSON object per line. "test" comes last so
 * the replay LLM provider and the Testcontainers database still apply; {@code job} makes the app non-web.
 * <p>
 * The profiles are set as {@code spring.profiles.active}, the way the job runner gets them
 * ({@code SPRING_PROFILES_ACTIVE}): since Spring Boot 4.1.2, profiles from {@code @ActiveProfiles} are not yet active
 * when logback reads {@code <springProfile>}, so the test would see the human-readable format. It also runs in its own
 * Failsafe execution (own JVM, see {@code app/pom.xml}): logback is set up once per JVM, and after other ITs it would
 * already hold the human-readable format.
 */
@SpringBootTest(properties = "spring.profiles.active=job,test")
@Import({TestcontainersConfig.class, HashingDocumentEmbedder.class, HashingQueryEmbedder.class})   // test profile: hashing
@ExtendWith(OutputCaptureExtension.class)
class JsonLoggingIT {

    private static final Logger log = LoggerFactory.getLogger(JsonLoggingIT.class);

    @Test
    void job_profile_logs_json_with_the_correlation_id(CapturedOutput output) throws Exception {
        MDC.put("correlationId", "job-42");
        try {
            log.info("hello from the job profile");
        } finally {
            MDC.remove("correlationId");
        }

        String line = output.getAll().lines()
                .filter(l -> l.contains("hello from the job profile"))
                .findFirst()
                .orElseThrow();
        JsonNode json = JsonMapper.builder().build().readTree(line);

        assertThat(json.get("message").asText()).isEqualTo("hello from the job profile");
        assertThat(json.get("level").asText()).isEqualTo("INFO");
        assertThat(json.get("app").asText()).isEqualTo("briefwise");
        assertThat(json.get("correlationId").asText()).isEqualTo("job-42");
    }
}
