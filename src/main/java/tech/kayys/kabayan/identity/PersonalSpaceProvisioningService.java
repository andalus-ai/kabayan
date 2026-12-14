package tech.kayys.kabayan.identity;

import java.util.Objects;
import java.util.UUID;

/**
 * Application service for idempotent first-login account provisioning.
 *
 * <p>Call only after an authentication adapter has verified the caller and
 * produced an {@link AuthenticatedPrincipal}. This service does not validate
 * credentials, accept owner IDs from requests, or establish authorization.</p>
 */
public final class PersonalSpaceProvisioningService {
    private final PersonalSpaceProvisioningRepository repository;

    public PersonalSpaceProvisioningService(PersonalSpaceProvisioningRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    /**
     * Ensures the verified principal has an owner and active default space.
     * Repeated calls converge on the same persisted scope.
     */
    public PersonalSpaceScope ensureProvisioned(AuthenticatedPrincipal principal) {
        Objects.requireNonNull(principal, "principal");
        OwnerId candidateOwner = new OwnerId("owner_" + UUID.randomUUID());
        PersonalSpaceId candidateSpace = new PersonalSpaceId("space_" + UUID.randomUUID());
        return repository.ensureDefaultSpace(principal, candidateOwner, candidateSpace);
    }
}
