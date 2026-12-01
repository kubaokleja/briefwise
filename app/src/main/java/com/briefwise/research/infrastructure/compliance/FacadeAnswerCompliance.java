package com.briefwise.research.infrastructure.compliance;

import com.briefwise.compliance.ComplianceFacade;
import com.briefwise.compliance.ComplianceFacade.PassageView;
import com.briefwise.compliance.ComplianceFacade.TextCheckRequest;
import com.briefwise.compliance.ComplianceFacade.ViolationView;
import com.briefwise.research.domain.model.Claim;
import com.briefwise.research.domain.port.AnswerCompliance;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The compliance rules on a research answer (ADR 0038, A4). Each kept claim is a passage with its cited source ids as
 * citations; the full text is the claims as shown. The answer is internal to the RM and carries no client disclaimer,
 * so the disclaimer rule is not applied.
 */
@Component
class FacadeAnswerCompliance implements AnswerCompliance {

    static final String DISCLAIMER_RULE = "DISCLAIMER_REQUIRED";

    private final ComplianceFacade compliance;

    FacadeAnswerCompliance(ComplianceFacade compliance) {
        this.compliance = compliance;
    }

    @Override
    public Optional<String> checkQuestion(String question) {
        ComplianceFacade.QuestionCheckView check = compliance.checkQuestion(question);
        return check.allowed() ? Optional.empty() : check.rule();
    }

    @Override
    public Optional<String> checkAnswer(List<Claim> claims) {
        String fullText = claims.stream().map(Claim::text).collect(Collectors.joining("\n"));
        return compliance.checkText(new TextCheckRequest(
                        claims.stream().map(c -> new PassageView(c.text(), c.sourceIds().size())).toList(), fullText))
                .violations().stream()
                .map(ViolationView::rule)
                .filter(rule -> !DISCLAIMER_RULE.equals(rule))
                .findFirst();
    }
}
