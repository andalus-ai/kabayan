package tech.kayys.kabayan.identity;

import java.util.Objects;

/**
 * Trusted identity mapping for one authorized Kabayan personal-space invocation.
 *
 * <p>The Runtime tenant and user identifiers are explicitly mapped values. They
 * must not be inferred from the issuer, subject, owner ID or personal-space ID.
 * Construct this value only inside a trusted application boundary after
 * authentication and personal-space authorization.</p>
 */
public record RuntimeInvocationIdentity(
        AuthenticatedPrincipal principal,
        PersonalSpaceScope scope,
        RuntimeTenantId tenantId,
        RuntimeUserId userId) {

    public RuntimeInvocationIdentity {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(userId, "userId");
    }

    /** Avoid leaking identity and scope identifiers through accidental logging. */
    @Override
    public String toString() {
        return "RuntimeInvocationIdentity[principal=<redacted>, scope=<redacted>, tenantId=<redacted>, userId=<redacted>]";
    }
}
