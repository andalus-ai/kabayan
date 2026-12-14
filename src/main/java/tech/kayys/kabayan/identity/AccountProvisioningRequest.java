package tech.kayys.kabayan.identity;
import java.util.Objects;
/** Trusted provisioning input; the caller must already have verified the external identity. */
public record AccountProvisioningRequest(OwnerId ownerId, AuthenticatedPrincipal principal, PersonalSpaceId initialPersonalSpaceId) {
    public AccountProvisioningRequest {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(initialPersonalSpaceId, "initialPersonalSpaceId");
    }
}
