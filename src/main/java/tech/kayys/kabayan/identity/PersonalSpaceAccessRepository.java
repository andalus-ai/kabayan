package tech.kayys.kabayan.identity;

import java.util.Optional;

/**
 * Persistence port for resolving a verified principal to one authorized
 * personal-space scope.
 *
 * <p>{@link #findAuthorizedScope(AuthenticatedPrincipal, Optional)} is one
 * logical atomic operation. Implementations must resolve the complete
 * issuer/subject identity, select the requested or uniquely configured
 * default space, and verify current membership against a consistent view of
 * the data. They must not expose an owner or space identifier supplied by an
 * untrusted caller as authorization evidence.</p>
 *
 * <p>Implementations should use a single database statement where practical,
 * or a transaction/isolation strategy that prevents identity, default-space
 * and membership checks from observing inconsistent snapshots. Missing,
 * ambiguous, inactive or unauthorized mappings return {@link Optional#empty()}.
 * Implementations must not silently choose among multiple default spaces.</p>
 */
public interface PersonalSpaceAccessRepository {

    /**
     * Resolves and authorizes a personal-space scope for a verified principal.
     *
     * @param principal identity assertion from a trusted authentication edge
     * @param requestedSpace optional caller-selected space; a selector only
     * @return the authorized scope, or empty when no unambiguous authorized
     *         scope exists
     */
    Optional<PersonalSpaceScope> findAuthorizedScope(
            AuthenticatedPrincipal principal,
            Optional<PersonalSpaceId> requestedSpace);
}
