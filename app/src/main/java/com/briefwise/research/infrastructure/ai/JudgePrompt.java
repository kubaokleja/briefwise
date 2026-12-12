package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.ResearchSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;

/**
 * The faithfulness judge prompt from {@code prompts/research-judge/} (ADR 0040). {@code system.md}: verdict
 * definitions and three synthetic examples (never from the golden set). {@code user.md}: the cited passages in a
 * {@code <data>} block, then the claim and its quote. The version and a SHA-256 of both files are in
 * {@code prompt.properties}; a test fails when the prompt changes without a bump.
 */
record JudgePrompt(String version, String recordedSha256, String system, String userTemplate) {

    static final String DIRECTORY = "prompts/research-judge/";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(passages|claim|quote)}");

    JudgePrompt {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(recordedSha256, "recordedSha256");
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(userTemplate, "userTemplate");
    }

    static JudgePrompt fromClasspath() {
        Properties properties = new Properties();
        try (InputStream in = new ClassPathResource(DIRECTORY + "prompt.properties").getInputStream()) {
            properties.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + DIRECTORY + "prompt.properties", e);
        }
        return new JudgePrompt(properties.getProperty("version"), properties.getProperty("sha256"),
                read("system.md"), read("user.md"));
    }

    /** One judge request; placeholders replaced in one pass, so passage text with {@code {claim}} stays literal. */
    String render(ClaimJudgeRequest request) {
        String passages = request.cited().stream().map(JudgePrompt::passage).collect(Collectors.joining());
        Matcher m = PLACEHOLDER.matcher(userTemplate);
        return m.replaceAll(match -> Matcher.quoteReplacement(switch (match.group(1)) {
            case "passages" -> passages;
            case "claim" -> request.claim().strip();
            default -> request.quote().strip();
        }));
    }

    private static String passage(ResearchSource s) {
        return "<passage id=\"" + s.id() + "\">" + s.text().strip() + "</passage>\n";
    }

    String contentSha256() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(system.getBytes(StandardCharsets.UTF_8));
            digest.update(userTemplate.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String read(String file) {
        try (InputStream in = new ClassPathResource(DIRECTORY + file).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + DIRECTORY + file, e);
        }
    }
}
