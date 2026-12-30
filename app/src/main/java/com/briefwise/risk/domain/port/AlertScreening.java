package com.briefwise.risk.domain.port;

import java.util.List;

/** The compliance check on text that reaches an RM. */
public interface AlertScreening {

    /** Names of the rules the text breaks; empty when it may be shown. */
    List<String> violations(String text);
}
