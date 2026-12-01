package tech.kayys.kabayan.identity;

import java.util.Objects;

/** Opaque user identifier issued by the configured Andalus Runtime identity mapping. */
public record RuntimeUserId(String value) {
    public RuntimeUserId {
        Objects.requireNonNull(value, "value");
        if (value.isBlank() || !value.equals(value.trim())) {
            throw new IllegalArgumentException("RuntimeUserId must be non-blank and have no surrounding whitespace");
        }
    }
}
