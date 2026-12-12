package com.briefwise.research.infrastructure.web;

import com.briefwise.research.ResearchFacade;
import com.briefwise.research.ResearchFacade.AskProgress;
import com.briefwise.research.ResearchFacade.AskRequest;
import com.briefwise.research.ResearchFacade.ResearchAnswerView;
import com.briefwise.research.ResearchFacade.StepView;
import com.briefwise.research.infrastructure.web.ResearchAnswerController.AskBody;
import com.briefwise.research.infrastructure.web.ResearchAnswerController.ResearchAnswerResponse;
import com.briefwise.shared.domain.exception.FeatureUnavailableException;
import com.briefwise.shared.domain.exception.ReplayMissException;
import com.briefwise.shared.domain.exception.UsageLimitExceededException;
import com.briefwise.shared.domain.model.Ticker;
import com.briefwise.shared.infrastructure.web.CorrelationIdFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Inbound adapter: the cited research answer as Server-Sent Events (M2 slice 8, ADR 0039). Calls the facade only.
 * <ol>
 *   <li>Before the stream: {@link ResearchFacade#checkCanAsk}. A bad question, a used-up budget or no chat model is a
 *       plain ProblemDetail (400, 429, 503), as on {@code POST /api/research/answers}.</li>
 *   <li>Then {@code started} {id}, {@code step} events and exactly one terminal event: {@code answer} (the stored
 *       answer, the same JSON as the plain POST) or {@code error} {status, title, detail}. Every payload but the
 *       answer carries the {@code correlationId}. Only validated text is ever sent: steps carry no model text.</li>
 * </ol>
 * The answer is built on a virtual thread with the request's correlation ID. If the client goes away or the stream
 * times out, the work goes on and the answer is stored; the client can reload it by the {@code started} id.
 */
@RestController
@RequestMapping("/api/research/answers")
class ResearchStreamController {

    private static final Logger log = LoggerFactory.getLogger(ResearchStreamController.class);

    private final ResearchFacade facade;
    private final ResearchStreamProperties properties;

    ResearchStreamController(ResearchFacade facade, ResearchStreamProperties properties) {
        this.facade = facade;
        this.properties = properties;
    }

    @Operation(summary = "Ask a research question; progress and the validated answer as Server-Sent Events",
            description = "Events: `started` (StreamStarted), `step` (StreamStep), then exactly one of `answer` "
                    + "(ResearchAnswerResponse) or `error` (StreamError). Errors found before the stream starts "
                    + "are plain ProblemDetail responses: 400, 429, 503.")
    @ApiResponse(responseCode = "200", description = "The event stream; each event's data is one of these",
            content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE, schema = @Schema(oneOf = {
                    StreamStarted.class, StreamStep.class, ResearchAnswerResponse.class, StreamError.class})))
    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter streamAnswer(@RequestBody AskBody body) {
        Optional<Ticker> ticker = Optional.ofNullable(body.ticker()).filter(t -> !t.isBlank()).map(Ticker::new);
        AskRequest request = new AskRequest(body.question(), ticker);
        facade.checkCanAsk(request);

        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        Stream stream = new Stream(new SseEmitter(properties.timeout().toMillis()), correlationId);
        Thread.ofVirtual().name("research-sse-" + correlationId).start(() -> {
            MDC.put(CorrelationIdFilter.MDC_KEY, correlationId);
            try {
                ResearchAnswerView answer = facade.ask(request, stream);
                stream.finish("answer", ResearchAnswerResponse.from(answer));
            } catch (RuntimeException e) {
                stream.finish("error", StreamError.of(e, correlationId));
            } finally {
                MDC.remove(CorrelationIdFilter.MDC_KEY);
            }
        });
        return stream.emitter;
    }

    /**
     * One open stream. Sends never throw into the answer: a failed send (client gone) is logged and the work goes on.
     * The first terminal event wins: after a timeout {@code error}, the later {@code answer} is not sent.
     */
    private static final class Stream implements AskProgress {

        private final SseEmitter emitter;
        private final String correlationId;
        private final AtomicBoolean finished = new AtomicBoolean();
        private volatile boolean clientGone;

        Stream(SseEmitter emitter, String correlationId) {
            this.emitter = emitter;
            this.correlationId = correlationId;
            emitter.onTimeout(() -> finish("error", new StreamError(HttpStatus.GATEWAY_TIMEOUT.value(),
                    HttpStatus.GATEWAY_TIMEOUT.getReasonPhrase(), "The answer took longer than the stream stays "
                    + "open; it is still stored when ready: reload it by the id of the started event", null,
                    correlationId)));
            emitter.onError(e -> clientGone = true);
        }

        @Override
        public void started(UUID answerId) {
            send("started", new StreamStarted(answerId, correlationId));
        }

        @Override
        public void step(StepView step) {
            send("step", StreamStep.of(step, correlationId));
        }

        void finish(String name, Object data) {
            if (finished.compareAndSet(false, true)) {
                send(name, data);
                emitter.complete();
            }
        }

        private void send(String name, Object data) {
            if (clientGone) {
                return;
            }
            try {
                emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                clientGone = true;
                log.info("Research stream: '{}' not delivered, the client went away or the stream ended ({}); "
                        + "the answer is still stored", name, e.getMessage());
            }
        }
    }

    /** {@code started}: the id the answer is stored under, for {@code GET /api/research/answers/{id}}. */
    record StreamStarted(UUID id, String correlationId) {}

    /**
     * {@code step}: {@code RETRIEVING}, {@code SOURCES_FOUND}, {@code ANSWERING}, {@code VALIDATING},
     * {@code COMPLIANCE}, in this order, a step that does not happen skipped; {@code elapsedMs} since the start.
     * {@code filings}, {@code news}, {@code move}: only on {@code SOURCES_FOUND}.
     */
    record StreamStep(@Schema(allowableValues = {"RETRIEVING", "SOURCES_FOUND", "ANSWERING", "VALIDATING",
                              "COMPLIANCE"}) String step,
                      long elapsedMs,
                      @Schema(types = {"integer", "null"}) Integer filings,
                      @Schema(types = {"integer", "null"}) Integer news,
                      @Schema(types = {"boolean", "null"}) Boolean move,
                      String correlationId) {

        static StreamStep of(StepView v, String correlationId) {
            return new StreamStep(v.step(), v.elapsedMs(), v.sources().map(s -> s.filings()).orElse(null),
                    v.sources().map(s -> s.news()).orElse(null), v.sources().map(s -> s.move()).orElse(null),
                    correlationId);
        }
    }

    /**
     * {@code error}, after the stream started: 429 (a budget ran out after the pre-check), 422 (replay mode, an
     * unrecorded input), 503 (no chat model), 504 (stream timeout; the answer is still stored), 500 (unexpected,
     * details only in the log under the {@code correlationId}).
     */
    record StreamError(int status, String title, String detail, @Schema(types = {"string", "null"}) String feature,
                       String correlationId) {

        static StreamError of(RuntimeException e, String correlationId) {
            return switch (e) {
                case UsageLimitExceededException u -> error(HttpStatus.TOO_MANY_REQUESTS, u.getMessage(),
                        u.feature(), correlationId);
                case ReplayMissException r -> error(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Replay mode answers only recorded inputs, and this one was never recorded (feature '"
                                + r.feature() + "')", r.feature(), correlationId);
                case FeatureUnavailableException f -> error(HttpStatus.SERVICE_UNAVAILABLE, f.getMessage(),
                        f.feature(), correlationId);
                case IllegalArgumentException i -> error(HttpStatus.BAD_REQUEST, i.getMessage(), null, correlationId);
                default -> {
                    log.error("Research stream failed", e);
                    yield error(HttpStatus.INTERNAL_SERVER_ERROR, "The answer failed; see the log under the "
                            + "correlation ID", null, correlationId);
                }
            };
        }

        private static StreamError error(HttpStatus status, String detail, String feature, String correlationId) {
            return new StreamError(status.value(), status.getReasonPhrase(), detail, feature, correlationId);
        }
    }
}
