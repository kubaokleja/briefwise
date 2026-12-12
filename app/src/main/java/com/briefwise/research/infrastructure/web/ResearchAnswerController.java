package com.briefwise.research.infrastructure.web;

import com.briefwise.research.ResearchFacade;
import com.briefwise.research.ResearchFacade.AnswerSourceView;
import com.briefwise.research.ResearchFacade.AskRequest;
import com.briefwise.research.ResearchFacade.ClaimView;
import com.briefwise.research.ResearchFacade.DroppedClaimView;
import com.briefwise.research.ResearchFacade.ResearchAnswerView;
import com.briefwise.shared.domain.model.Ticker;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Inbound adapter: the cited research answer (M2 slice 7, ADR 0038), non-streaming; slice 8 adds the SSE variant.
 * Calls the facade only. 400 for a blank or too long question or a malformed ticker, 429 when a daily budget is used
 * up, 422 in replay mode for an unrecorded input, 503 without a chat model. Source text is third-party text: the UI
 * renders it as text only.
 */
@RestController
@RequestMapping("/api/research/answers")
class ResearchAnswerController {

    private final ResearchFacade facade;

    ResearchAnswerController(ResearchFacade facade) {
        this.facade = facade;
    }

    @PostMapping
    ResearchAnswerResponse askQuestion(@RequestBody AskBody body) {
        Optional<Ticker> ticker = Optional.ofNullable(body.ticker()).filter(t -> !t.isBlank()).map(Ticker::new);
        return ResearchAnswerResponse.from(facade.ask(new AskRequest(body.question(), ticker)));
    }

    @GetMapping("/{id}")
    ResearchAnswerResponse getAnswer(@PathVariable UUID id) {
        return ResearchAnswerResponse.from(facade.getAnswer(id));
    }

    /** {@code question}: at most 1,000 characters; {@code ticker}: the company asked about, optional. */
    record AskBody(String question, @Schema(types = {"string", "null"}) String ticker) {}

    /**
     * {@code status}: {@code ANSWERED}, {@code NO_ANSWER} ("I don't know") or {@code REFUSED}. {@code text} is what
     * the RM sees; {@code aiGenerated} marks model text. {@code confidence} only when answered; {@code refusalRule}
     * only when refused; {@code model} / {@code promptVersion} null when no LLM was called.
     */
    record ResearchAnswerResponse(
            UUID id, String question, List<String> tickers, String status, String text, boolean aiGenerated,
            List<ClaimResponse> claims, List<SourceResponse> sources,
            @Schema(types = {"string", "null"}, allowableValues = {"LOW", "MEDIUM", "HIGH"}) String confidence,
            @Schema(types = {"string", "null"}) String refusalRule, boolean fallback,
            List<DroppedClaimResponse> dropped,
            @Schema(types = {"string", "null"}) String model,
            @Schema(types = {"string", "null"}) String promptVersion, Instant createdAt) {

        static ResearchAnswerResponse from(ResearchAnswerView v) {
            return new ResearchAnswerResponse(v.id(), v.question(), v.tickers().stream().map(Ticker::symbol).toList(),
                    v.status(), v.text(), v.aiGenerated(), v.claims().stream().map(ClaimResponse::from).toList(),
                    v.sources().stream().map(SourceResponse::from).toList(), v.confidence().orElse(null),
                    v.refusalRule().orElse(null), v.fallback(),
                    v.dropped().stream().map(DroppedClaimResponse::from).toList(), v.model().orElse(null),
                    v.promptVersion().orElse(null), v.createdAt());
        }
    }

    /** A kept claim with the ids of the sources it cites and its verbatim quote. */
    record ClaimResponse(String text, List<String> sourceIds, String quote) {

        static ClaimResponse from(ClaimView v) {
            return new ClaimResponse(v.text(), v.sourceIds(), v.quote());
        }
    }

    /**
     * {@code id} as cited ({@code M1}, {@code N1}, {@code F1}); {@code similarity} only for filing passages; {@code url}
     * the EDGAR document or news article (untrusted: render only http(s)), null for the move.
     */
    record SourceResponse(String id, String type, String sourceRef, String label, String text,
                          @Schema(types = {"number", "null"}) Double similarity,
                          @Schema(types = {"string", "null"}) String url) {

        static SourceResponse from(AnswerSourceView v) {
            return new SourceResponse(v.id(), v.type(), v.sourceRef(), v.label(), v.text(),
                    v.similarity().orElse(null), v.url().orElse(null));
        }
    }

    /** A claim the validator removed, with the {@code reason} and what failed. */
    record DroppedClaimResponse(String text, List<String> sourceIds, String quote, String reason, String detail) {

        static DroppedClaimResponse from(DroppedClaimView v) {
            return new DroppedClaimResponse(v.text(), v.sourceIds(), v.quote(), v.reason(), v.detail());
        }
    }
}
