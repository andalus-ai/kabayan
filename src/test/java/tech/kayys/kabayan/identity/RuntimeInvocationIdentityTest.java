package tech.kayys.kabayan.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RuntimeInvocationIdentityTest {

    @Test
    void preservesExplicitRuntimeMappingWithoutConflatingKabayanIdentifiers() {
        var principal = new AuthenticatedPrincipal("https://identity.example", "subject-42");
        var scope = new PersonalSpaceScope(new OwnerId("owner-7"), new PersonalSpaceId("space-9"));

        var identity = new RuntimeInvocationIdentity(
                principal,
                scope,
                new RuntimeTenantId("runtime-tenant-a"),
                new RuntimeUserId("runtime-user-b"));

        assertEquals(principal, identity.principal());
        assertEquals(scope, identity.scope());
        assertEquals("runtime-tenant-a", identity.tenantId().value());
        assertEquals("runtime-user-b", identity.userId().value());
        assertTrue(identity.toString().contains("<redacted>"));
        assertTrue(!identity.toString().contains("subject-42"));
        assertTrue(!identity.toString().contains("runtime-tenant-a"));
    }

    @Test
    void rejectsMissingMappingComponents() {
        var principal = new AuthenticatedPrincipal("issuer", "subject");
        var scope = new PersonalSpaceScope(new OwnerId("owner"), new PersonalSpaceId("space"));

        assertThrows(NullPointerException.class, () -> new RuntimeInvocationIdentity(
                principal, scope, null, new RuntimeUserId("runtime-user")));
        assertThrows(NullPointerException.class, () -> new RuntimeInvocationIdentity(
                principal, scope, new RuntimeTenantId("runtime-tenant"), null));
    }

    @Test
    void rejectsBlankRuntimeIdentifiers() {
        assertThrows(IllegalArgumentException.class, () -> new RuntimeTenantId(" "));
        assertThrows(IllegalArgumentException.class, () -> new RuntimeUserId(" "));
    }
}
