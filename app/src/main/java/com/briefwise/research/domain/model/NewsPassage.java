package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.model.Ticker;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A recent classified news item about the asked company (ADR 0038, A2). Headline and summary are the provider's text,
 * untrusted: screened before they become a source. The classifier's rationale is not used: it is model text, not
 * evidence.
 */
public record NewsPassage(UUID id, Ticker ticker, String headline, String summary, String source,
                          Instant publishedAt, Optional<String> url) {

    public NewsPassage {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(ticker, "ticker");
        Objects.requireNonNull(headline, "headline");
        summary = summary == null ? "" : summary;
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(publishedAt, "publishedAt");
        Objects.requireNonNull(url, "url");
    }

    /** A passage without an article link (tests). */
    public NewsPassage(UUID id, Ticker ticker, String headline, String summary, String source, Instant publishedAt) {
        this(id, ticker, headline, summary, source, publishedAt, Optional.empty());
    }

    /** What the model sees and the validator checks: headline, then the summary if there is one. */
    public String text() {
        return summary.isBlank() ? headline.strip() : headline.strip() + "\n" + summary.strip();
    }

    /** {@code sourceRef} is the news item id; the label names the outlet and the UTC publication day. */
    public SourceContent toSource() {
        LocalDate day = LocalDate.ofInstant(publishedAt, ZoneOffset.UTC);
        return new SourceContent(id.toString(), source + " " + day + ": " + headline.strip(), text(),
                Optional.empty(), url);
    }
}
