package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.EvalBatch;
import java.util.List;

/**
 * Outbound port: the answer eval's answers in one batch (ADR 0040), with the production prompt, schema, model, max
 * tokens and effort, but no re-ask: the eval measures the first attempt. Results are keyed by the answer id; each is a
 * {@link AnswererResult.Drafted} or a {@link AnswererResult.Failed} (errored, expired or unusable output).
 */
public interface BatchAnswerer {

    EvalBatch<AnswererResult> answerAll(List<AnswerRequest> requests);
}
