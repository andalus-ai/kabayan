package tech.kayys.kabayan.identity;

import java.util.Objects;
import java.util.Optional;

/**
 * Composes the trusted identity pipeline in the required order:
 * principal -> authorized Kabayan scope -> explicit Runtime identity.
 *
 * <p>The principal must already have been produced by a trusted authentication
 * adapter. This service does not parse credentials or authenticate callers.</p>
 */
public final class AuthorizedInvocationContextResolver {

    private final PersonalSpaceScopeResolver scopeResolver;
    private final RuntimeIdentityMappingService runtimeIdentityMapping;

    public AuthorizedInvocationContextResolver(
            PersonalSpaceScopeResolver scopeResolver,
            RuntimeIdentityMappingService runtimeIdentityMapping) {
        this.scopeResolver = Objects.requireNonNull(scopeResolver, "scopeResolver");
        this.runtimeIdentityMapping = Objects.requireNonNull(runtimeIdentityMapping, "runtimeIdentityMapping");
    }

    public AuthorizedInvocationContext resolve(
            AuthenticatedPrincipal principal,
            Optional<PersonalSpaceId> requestedSpace) {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(requestedSpace, "requestedSpace");

        PersonalSpaceScope scope = scopeResolver.resolve(principal, requestedSpace);
        if (scope == null) {
            throw new PersonalSpaceAccessDeniedException();
        }

        RuntimeInvocationIdentity runtimeIdentity =
                runtimeIdentityMapping.resolve(principal, scope);
        return new AuthorizedInvocationContext(principal, scope, runtimeIdentity);
    }
}
