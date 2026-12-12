package com.briefwise.research.infrastructure.ai;

import com.briefwise.research.domain.model.AnswerRequest;
import com.briefwise.research.domain.model.AnswererResult;
import com.briefwise.research.domain.model.ClaimJudgeRequest;
import com.briefwise.research.domain.model.EvalBatch;
import com.briefwise.research.domain.model.JudgedClaim.Judgement;
import com.briefwise.research.domain.port.BatchAnswerer;
import com.briefwise.research.domain.port.BatchClaimJudge;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** Without the Anthropic chat model there is no Message Batches API: the answer eval is refused, never faked. */
@Component
@ConditionalOnExpression("'${spring.ai.model.chat:none}' != 'anthropic'")
class NoBatchEvalModel implements BatchAnswerer, BatchClaimJudge {

    private static final String REASON = "the answer eval needs the Anthropic chat model (spring.ai.model.chat=anthropic)";

    @Override
    public EvalBatch<AnswererResult> answerAll(List<AnswerRequest> requests) {
        return new EvalBatch.Refused<>(REASON);
    }

    @Override
    public EvalBatch<Optional<Judgement>> judgeAll(List<ClaimJudgeRequest> requests) {
        return new EvalBatch.Refused<>(REASON);
    }
}
