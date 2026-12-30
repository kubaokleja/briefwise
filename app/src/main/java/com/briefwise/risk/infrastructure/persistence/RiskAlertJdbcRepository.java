package com.briefwise.risk.infrastructure.persistence;

import com.briefwise.risk.domain.model.AlertType;
import com.briefwise.risk.domain.model.RiskAlert;
import com.briefwise.risk.domain.model.SubjectType;
import com.briefwise.risk.domain.port.QuantRuns;
import com.briefwise.risk.domain.port.RiskAlertRepository;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Alerts, and the read side of the batch's run log. */
@Component
class RiskAlertJdbcRepository implements RiskAlertRepository, QuantRuns {

    private final JdbcTemplate jdbc;

    RiskAlertJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean saveIfAbsent(RiskAlert alert) {
        return jdbc.update("""
                        INSERT INTO risk_alerts
                            (alert_type, subject_type, subject, as_of, observed, threshold, explanation, model_name,
                             model_version, data_through)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (alert_type, subject, as_of) DO NOTHING
                        """,
                alert.type().name(), alert.subjectType().name(), alert.subject(), alert.asOf(), alert.observed(),
                alert.threshold(), alert.explanation(), alert.modelName(), alert.modelVersion(), alert.dataThrough()) == 1;
    }

    @Override
    public List<RiskAlert> findByAsOf(LocalDate asOf) {
        return jdbc.query("""
                        SELECT alert_type, subject_type, subject, as_of, observed, threshold, explanation, model_name,
                               model_version, data_through
                        FROM risk_alerts WHERE as_of = ? ORDER BY alert_type, subject
                        """,
                (row, i) -> new RiskAlert(AlertType.valueOf(row.getString("alert_type")),
                        SubjectType.valueOf(row.getString("subject_type")), row.getString("subject"),
                        row.getObject("as_of", LocalDate.class), row.getDouble("observed"),
                        row.getDouble("threshold"), row.getString("explanation"),
                        row.getString("model_name"), row.getString("model_version"),
                        row.getObject("data_through", LocalDate.class)),
                asOf);
    }

    @Override
    public Optional<LocalDate> latestSuccessfulAsOf() {
        return Optional.ofNullable(jdbc.queryForObject("SELECT max(as_of) FROM quant_runs WHERE status = 'SUCCEEDED'",
                Date.class)).map(Date::toLocalDate);
    }
}
