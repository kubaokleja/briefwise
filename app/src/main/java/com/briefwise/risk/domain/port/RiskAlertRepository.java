package com.briefwise.risk.domain.port;

import com.briefwise.risk.domain.model.RiskAlert;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RiskAlertRepository {

    /** @return false when an alert of this type for this subject and day already exists; the old one stays */
    boolean saveIfAbsent(RiskAlert alert);

    List<RiskAlert> findByAsOf(LocalDate asOf);

    Optional<LocalDate> latestAsOf();
}
