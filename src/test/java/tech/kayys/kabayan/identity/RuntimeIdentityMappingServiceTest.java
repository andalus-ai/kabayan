package tech.kayys.kabayan.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RuntimeIdentityMappingServiceTest {

    private final AuthenticatedPrincipal principal =
            new AuthenticatedPrincipal("issuer-a", "subject-a");
    private final PersonalSpaceScope scope =
            new PersonalSpaceScope(new OwnerId("owner-a"), new PersonalSpaceId("space-a"));

    @Test
    void returnsOnlyMappingBoundToRequestedPrincipalAndScope() {
        RuntimeIdentityResolver resolver = (requestedPrincipal, requestedScope) ->
                new RuntimeInvocationIdentity(
                        requestedPrincipal,
                        requestedScope,
                        new RuntimeTenantId("tenant-1"),
                        new RuntimeUserId("user-1"));

        var result = new RuntimeIdentityMappingService(resolver).resolve(principal, scope);

        assertEquals(principal, result.principal());
        assertEquals(scope, result.scope());
        assertEquals("tenant-1", result.tenantId().value());
    }

    @Test
    void rejectsResolverResultForDifferentPrincipal() {
        RuntimeIdentityResolver resolver = (requestedPrincipal, requestedScope) ->
                new RuntimeInvocationIdentity(
                        new AuthenticatedPrincipal("issuer-b", "subject-b"),
                        requestedScope,
                        new RuntimeTenantId("tenant-1"),
                        new RuntimeUserId("user-1"));

        assertThrows(IdentityMappingException.class,
                () -> new RuntimeIdentityMappingService(resolver).resolve(principal, scope));
    }

    @Test
    void rejectsResolverResultForDifferentPersonalSpace() {
        RuntimeIdentityResolver resolver = (requestedPrincipal, requestedScope) ->
                new RuntimeInvocationIdentity(
                        requestedPrincipal,
                        new PersonalSpaceScope(new OwnerId("owner-b"), new PersonalSpaceId("space-b")),
                        new RuntimeTenantId("tenant-1"),
                        new RuntimeUserId("user-1"));

        assertThrows(IdentityMappingException.class,
                () -> new RuntimeIdentityMappingService(resolver).resolve(principal, scope));
    }

    @Test
    void rejectsNullResolverResult() {
        RuntimeIdentityResolver resolver = (requestedPrincipal, requestedScope) -> null;

        assertThrows(IdentityMappingException.class,
                () -> new RuntimeIdentityMappingService(resolver).resolve(principal, scope));
    }
}
