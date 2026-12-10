package tech.kayys.kabayan.identity;

import java.util.Objects;
import java.util.Optional;

/**
 * Resolves an authenticated principal into a data-access scope.
 *
 * <p>The repository performs identity lookup, requested/default-space
 * selection and current-membership authorization as one logical operation.
 * This avoids composing multiple independently timed reads into an
 * authorization decision.</p>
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

        return accessRepository.findAuthorizedScope(principal, requestedSpace)
                .orElseThrow(PersonalSpaceAccessDeniedException::new);
    }
}
