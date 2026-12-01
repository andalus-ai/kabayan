package tech.kayys.kabayan.agent;

import java.util.Objects;

/** Opaque identifier returned by a Kabayan agent invocation provider. */
public record AgentRunId(String value) {
    public AgentRunId {
        Objects.requireNonNull(value, "value");
        if (value.isBlank() || !value.equals(value.trim())) {
            throw new IllegalArgumentException("AgentRunId must be non-blank and have no surrounding whitespace");
        }
    }
}
