package tech.kayys.kabayan.agent;

import org.junit.jupiter.api.Test;
import tech.kayys.kabayan.session.RuntimeResourceKind;
import tech.kayys.kabayan.session.RuntimeResourceRef;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RuntimeRunReferenceTest {

    @Test
    void mapsAndalusRunIdToExecutionResourceWithoutChangingOpaqueId() {
        RuntimeRunReference reference = RuntimeRunReference.fromAndalusRuntime(
                "execution-123", "andalus-runtime", "local");

        assertEquals(new AgentRunId("execution-123"), reference.runId());
        assertEquals(new RuntimeResourceRef(
                "andalus-runtime", RuntimeResourceKind.EXECUTION, "execution-123", "local"),
                reference.execution());
    }

    @Test
    void rejectsMismatchedRunAndExecutionIds() {
        assertThrows(IllegalArgumentException.class, () -> new RuntimeRunReference(
                new AgentRunId("run-123"),
                new RuntimeResourceRef(
                        "andalus-runtime", RuntimeResourceKind.EXECUTION, "execution-456", "local")));
    }

    @Test
    void rejectsNonExecutionResourceKinds() {
        assertThrows(IllegalArgumentException.class, () -> new RuntimeRunReference(
                new AgentRunId("session-123"),
                new RuntimeResourceRef(
                        "andalus-runtime", RuntimeResourceKind.OPERATOR_SESSION, "session-123", "local")));
    }

    @Test
    void rejectsBlankRunIds() {
        assertThrows(IllegalArgumentException.class, () ->
                RuntimeRunReference.fromAndalusRuntime(" ", "andalus-runtime", "local"));
    }
}
