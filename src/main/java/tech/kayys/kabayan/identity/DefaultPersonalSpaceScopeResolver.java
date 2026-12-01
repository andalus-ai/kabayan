package tech.kayys.kabayan.identity;

import java.util.Objects;
import java.util.Optional;

/**
 * Resolves an authenticated principal into a data-access scope.
 *
 * <p>All authorization decisions are delegated to the access repository. A
 * requested space is only a selector: it is always checked against the owner
 * resolved from the principal. Default-space selection is also re-authorized
 * on every call so stale defaults or revoked membership fail closed.</p>
 */
public final class DefaultPersonalSpaceScopeResolver implements PersonalSpaceScopeResolver {

    private final PersonalSpaceAccessRepository accessRepository;

    public DefaultPersonalSpaceScopeResolver(PersonalSpaceAccessRepository accessRepository) {
        this.accessRepository = Objects.requireNonNull(accessRepository, "accessRepository");
    }

    @Override
    public PersonalSpaceScope resolve(
            AuthenticatedPrincipal principal,
            Optional<PersonalSpaceId> requestedSpace) {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(requestedSpace, "requestedSpace");

        OwnerId ownerId = accessRepository.findOwner(principal)
                .orElseThrow(PersonalSpaceAccessDeniedException::new);

        PersonalSpaceId spaceId = requestedSpace
                .or(() -> accessRepository.findDefaultPersonalSpace(ownerId))
                .orElseThrow(PersonalSpaceAccessDeniedException::new);

        if (!accessRepository.isAuthorized(ownerId, spaceId)) {
            throw new PersonalSpaceAccessDeniedException();
        }

        return new PersonalSpaceScope(ownerId, spaceId);
    }
}
