package tech.kayys.kabayan.identity;

import java.util.Objects;

/** Opaque tenant identifier issued by the configured Andalus Runtime identity mapping. */
public record RuntimeTenantId(String value) {
    public RuntimeTenantId {
        Objects.requireNonNull(value, "value");
        if (value.isBlank() || !value.equals(value.trim())) {
            throw new IllegalArgumentException("RuntimeTenantId must be non-blank and have no surrounding whitespace");
        }
    }
}
