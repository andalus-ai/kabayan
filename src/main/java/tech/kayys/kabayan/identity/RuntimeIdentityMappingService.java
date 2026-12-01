package tech.kayys.kabayan.identity;

import java.util.Objects;

/**
 * Validates the result of the trusted Runtime identity mapping adapter before
 * it can be used to construct an invocation context.
 */
public final class RuntimeIdentityMappingService {

    private final RuntimeIdentityResolver resolver;

    public RuntimeIdentityMappingService(RuntimeIdentityResolver resolver) {
        this.resolver = Objects.requireNonNull(resolver, "resolver");
    }

    public RuntimeInvocationIdentity resolve(
            AuthenticatedPrincipal principal,
            PersonalSpaceScope scope) {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(scope, "scope");

        RuntimeInvocationIdentity resolved = resolver.resolve(principal, scope);
        if (resolved == null
                || !principal.equals(resolved.principal())
                || !scope.equals(resolved.scope())) {
            throw new IdentityMappingException();
        }
        return resolved;
    }
}
