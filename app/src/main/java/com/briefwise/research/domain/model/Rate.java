package com.briefwise.research.domain.model;

import java.util.Locale;
import java.util.OptionalDouble;

/** {@code hits} of {@code total} cases or claims; not measured when {@code total} is 0. */
public record Rate(int hits, int total) {

    public Rate {
        if (hits < 0 || total < 0 || hits > total) {
            throw new IllegalArgumentException("invalid rate " + hits + "/" + total);
        }
    }

    public OptionalDouble value() {
        return total == 0 ? OptionalDouble.empty() : OptionalDouble.of((double) hits / total);
    }

    @Override
    public String toString() {
        return value().isPresent()
                ? String.format(Locale.ROOT, "%.3f (%d/%d)", value().getAsDouble(), hits, total)
                : "n/a (0 cases)";
    }
}
