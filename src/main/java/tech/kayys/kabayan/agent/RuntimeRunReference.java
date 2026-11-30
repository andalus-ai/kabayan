package tech.kayys.kabayan.agent;

import java.util.Objects;
import tech.kayys.kabayan.session.RuntimeResourceKind;
import tech.kayys.kabayan.session.RuntimeResourceRef;

/**
 * Explicit mapping between a Kabayan run identity and its provider-side
 * execution resource.
 *
 * <p>The current Andalus {@code RuntimeAgentClient} returns
 * {@code execution.id()} as {@code AgentResponse.runId}. This mapping is
 * therefore valid for that concrete implementation only; callers must not
 * infer the same relationship for another provider or client implementation.</p>
 */
public record RuntimeRunReference(AgentRunId runId, RuntimeResourceRef execution) {
    public RuntimeRunReference {
        Objects.requireNonNull(runId, "runId");
        Objects.requireNonNull(execution, "execution");
        if (execution.kind() != RuntimeResourceKind.EXECUTION) {
            throw new IllegalArgumentException("Runtime run reference must point to an EXECUTION resource");
        }
        if (!runId.value().equals(execution.resourceId())) {
            throw new IllegalArgumentException("Run ID must match the mapped Runtime execution ID");
        }
    }

    /**
     * Maps an {@code AgentResponse.runId} from the audited Andalus
     * {@code RuntimeAgentClient} implementation to its execution resource.
     */
    public static RuntimeRunReference fromAndalusRuntime(
            String runId, String provider, String environment) {
        AgentRunId typedRunId = new AgentRunId(runId);
        RuntimeResourceRef execution = new RuntimeResourceRef(
                provider, RuntimeResourceKind.EXECUTION, typedRunId.value(), environment);
        return new RuntimeRunReference(typedRunId, execution);
    }
}
