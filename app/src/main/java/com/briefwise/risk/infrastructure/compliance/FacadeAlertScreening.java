package com.briefwise.risk.infrastructure.compliance;

import com.briefwise.compliance.ComplianceFacade;
import com.briefwise.compliance.ComplianceFacade.PassageView;
import com.briefwise.compliance.ComplianceFacade.TextCheckRequest;
import com.briefwise.compliance.ComplianceFacade.ViolationView;
import com.briefwise.risk.domain.port.AlertScreening;
import java.util.List;
import org.springframework.stereotype.Component;

/** An alert cites its own figures, so it counts as one cited passage; the disclaimer is shown with it. */
@Component
class FacadeAlertScreening implements AlertScreening {

    private final ComplianceFacade compliance;

    FacadeAlertScreening(ComplianceFacade compliance) {
        this.compliance = compliance;
    }

    @Override
    public List<String> violations(String text) {
        return compliance.checkText(new TextCheckRequest(List.of(new PassageView(text, 1)),
                        text + "\n\n" + compliance.disclaimer()))
                .violations().stream().map(ViolationView::rule).toList();
    }
}
