package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.AnswerRequest;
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
 * The answer prompt from {@code prompts/research-answer/} (ADR 0038). {@code system.md} is the stable prefix: rules
 * and two synthetic examples (never from the golden set). {@code user.md} is the variable part: the sources as
 * {@code <passage>} blocks in id order (move, news, filings), then the question last. Source text goes in unchanged,
 * because the validator checks quotes and numbers against exactly this text; it was screened before. The version and
 * a SHA-256 of both files are in {@code prompt.properties}, so a test fails when the prompt changes without a bump.
 */
record ResearchAnswerPrompt(String version, String recordedSha256, String system, String userTemplate) {

    static final String DIRECTORY = "prompts/research-answer/";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(passages|question)}");

    ResearchAnswerPrompt {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(recordedSha256, "recordedSha256");
        Objects.requireNonNull(system, "system");
        Objects.requireNonNull(userTemplate, "userTemplate");
    }

    static ResearchAnswerPrompt fromClasspath() {
        Properties properties = new Properties();
        try (InputStream in = new ClassPathResource(DIRECTORY + "prompt.properties").getInputStream()) {
            properties.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + DIRECTORY + "prompt.properties", e);
        }
        return new ResearchAnswerPrompt(properties.getProperty("version"), properties.getProperty("sha256"),
                read("system.md"), read("user.md"));
    }

    /**
     * The data block and question of one request. Deterministic for the same sources and question, so the replay key
     * is stable. Placeholders are replaced in one pass, so source text containing {@code {question}} stays literal.
     */
    String render(AnswerRequest request) {
        String passages = request.sources().all().stream().map(ResearchAnswerPrompt::passage)
                .collect(Collectors.joining());
        String question = request.question().strip();
        Matcher m = PLACEHOLDER.matcher(userTemplate);
        return m.replaceAll(match -> Matcher.quoteReplacement(
                match.group(1).equals("passages") ? passages : question));
    }

    private static String passage(ResearchSource s) {
        return "<passage id=\"" + s.id() + "\" type=\"" + s.type() + "\" source=\"" + attribute(s.label()) + "\">"
                + s.text().strip() + "</passage>\n";
    }

    private static String attribute(String value) {
        return value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
                .replace('\n', ' ');
    }

    /** SHA-256 over both prompt files, as recorded in {@code prompt.properties}. */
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
