package com.briefwise.research.domain.port;

import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import java.util.List;
import java.util.Optional;

/**
 * Outbound port: the faithfulness judge on every kept claim, in one batch (ADR 0040). Results by claim key; an empty
 * judgement when the request failed or the output was unusable.
 */
public interface BatchClaimJudge {

    EvalBatch<Optional<Judgement>> judgeAll(List<ClaimJudgeRequest> requests);
}
