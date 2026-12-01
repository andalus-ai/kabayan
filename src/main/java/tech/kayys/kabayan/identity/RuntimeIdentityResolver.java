package tech.kayys.kabayan.identity;

/**
 * Trusted adapter port mapping an authenticated, authorized Kabayan scope to
 * the exact Runtime tenant and user identities accepted by its deployment.
 *
 * <p>Implementations must verify that the supplied principal is authenticated
 * and authorized for the supplied scope. Runtime IDs must come from an explicit
 * deployment mapping; never copy owner/space/issuer/subject values by convention,
 * accept IDs from request context, or use a default tenant.</p>
 */
@FunctionalInterface
public interface RuntimeIdentityResolver {

    /**
     * Resolve a trusted invocation identity for the requested principal and scope.
     *
     * @throws IdentityMappingException if no valid Runtime identity mapping exists
     */
    RuntimeInvocationIdentity resolve(
            AuthenticatedPrincipal principal,
            PersonalSpaceScope scope);
}
