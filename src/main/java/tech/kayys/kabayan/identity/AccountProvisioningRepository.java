package tech.kayys.kabayan.identity;
/**
 * Trusted persistence port for atomically creating the initial owner, external
 * identity, personal space and active membership.
 *
 * The application service must authenticate the external identity before
 * calling this port. Never expose it directly to untrusted API callers.
 * Implementations must make exact retries converge on the existing scope and
 * reject identity rebinding or incompatible owner/space collisions.
 */
public interface AccountProvisioningRepository {
    /** Atomically creates or returns the exact previously provisioned account. */
    PersonalSpaceScope provision(AccountProvisioningRequest request);
    /** Deactivates the complete issuer/subject pair; false means unknown/inactive. */
    boolean deactivate(AuthenticatedPrincipal principal);
}
