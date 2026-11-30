package tech.kayys.kabayan.identity;

import java.util.Optional;

/**
 * Trusted boundary port that resolves an authenticated principal to an
 * authorized Kabayan personal-space scope.
 *
 * <p>An empty requested space means the resolver should select the principal's
 * default space according to product policy. Implementations must verify
 * membership/ownership for an explicitly requested space and fail closed when
 * access is not granted. They must not trust owner or space identifiers from
 * unverified request data.</p>
 */
@FunctionalInterface
public interface PersonalSpaceScopeResolver {

    /**
     * @param principal identity assertion from a trusted authentication adapter
     * @param requestedSpace optional space selected by the caller; never proof of access
     * @return the authorized owner and personal-space scope
     * @throws PersonalSpaceAccessDeniedException when no authorized scope exists
     */
    PersonalSpaceScope resolve(
            AuthenticatedPrincipal principal,
            Optional<PersonalSpaceId> requestedSpace);
}
