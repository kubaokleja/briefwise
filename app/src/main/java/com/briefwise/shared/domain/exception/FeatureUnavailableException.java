package com.briefwise.shared.domain.exception;

/**
 * A feature is switched off in this configuration (e.g. no chat model for research answers). Not the caller's fault
 * and not retried by waiting; inbound adapters translate it to HTTP 503.
 */
public class FeatureUnavailableException extends RuntimeException {

    private final String feature;

    public FeatureUnavailableException(String feature, String reason) {
        super("'" + feature + "' is not available: " + reason);
        this.feature = feature;
    }

    public String feature() {
        return feature;
    }
}
