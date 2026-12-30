package com.briefwise.jobs.infrastructure.risk;

import com.briefwise.jobs.domain.port.RiskPipeline;
import com.briefwise.risk.RiskFacade;
import com.briefwise.risk.RiskFacade.EvaluationView;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class FacadeRiskPipeline implements RiskPipeline {

    private final RiskFacade risk;

    FacadeRiskPipeline(RiskFacade risk) {
        this.risk = risk;
    }

    @Override
    public Map<String, Object> evaluateAlerts() {
        EvaluationView e = risk.evaluateAlerts();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("asOf", e.asOf().map(Object::toString).orElse("none"));
        result.put("stale", e.stale());
        result.put("instruments", e.instruments());
        result.put("portfolios", e.portfolios());
        result.put("raised", e.raised());
        result.put("rejected", e.rejected());
        return result;
    }
}
