package tech.kayys.kabayan.identity;

import java.util.Optional;

/**
 * Persistence port for resolving a verified principal to its owner and
 * checking access to personal spaces.
 *
 * <p>Implementations must use the complete issuer/subject pair as the external
 * identity key. The owner lookup must not accept caller-supplied owner IDs.
 * Membership checks must be scoped to the resolved owner.</p>
 */
public interface PersonalSpaceAccessRepository {

    /** Resolves the canonical Kabayan owner for a verified principal. */
    Optional<OwnerId> findOwner(AuthenticatedPrincipal principal);

    /** Returns the configured default personal space for an owner, if one exists. */
    Optional<PersonalSpaceId> findDefaultPersonalSpace(OwnerId ownerId);

    /** Checks whether the owner is currently authorized to access the space. */
    boolean isAuthorized(OwnerId ownerId, PersonalSpaceId personalSpaceId);
}
