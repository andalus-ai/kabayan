package tech.kayys.kabayan.identity;

import java.util.Objects;

/**
 * Fully resolved identity context for one Kabayan-to-Runtime invocation.
 *
 * <p>This value is created only after a trusted authentication adapter has
 * supplied the principal, Kabayan has authorized the personal-space scope,
 * and the deployment mapping has resolved explicit Runtime identifiers.</p>
 */
public record AuthorizedInvocationContext(
        AuthenticatedPrincipal principal,
        PersonalSpaceScope scope,
        RuntimeInvocationIdentity runtimeIdentity) {

    public AuthorizedInvocationContext {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(runtimeIdentity, "runtimeIdentity");
        if (!principal.equals(runtimeIdentity.principal())) {
            throw new IllegalArgumentException("Runtime identity principal does not match invocation principal");
        }
        if (!scope.equals(runtimeIdentity.scope())) {
            throw new IllegalArgumentException("Runtime identity scope does not match invocation scope");
        }
    }

    @Override
    public String toString() {
        return "AuthorizedInvocationContext[principal=<redacted>, scope=<redacted>, runtimeIdentity=<redacted>]";
    }
}
