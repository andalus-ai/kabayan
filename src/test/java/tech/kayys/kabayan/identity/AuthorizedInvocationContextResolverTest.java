package tech.kayys.kabayan.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class AuthorizedInvocationContextResolverTest {

    private static final AuthenticatedPrincipal PRINCIPAL =
            new AuthenticatedPrincipal("https://issuer.example", "subject-1");
    private static final PersonalSpaceScope SCOPE =
            new PersonalSpaceScope(new OwnerId("owner-1"), new PersonalSpaceId("space-1"));

    @Test
    void resolvesScopeBeforeMappingRuntimeIdentity() {
        var scopeResolved = new AtomicBoolean();
        PersonalSpaceScopeResolver scopeResolver = (principal, requestedSpace) -> {
            assertEquals(PRINCIPAL, principal);
            assertEquals(Optional.of(new PersonalSpaceId("space-1")), requestedSpace);
            scopeResolved.set(true);
            return SCOPE;
        };
        RuntimeIdentityResolver runtimeResolver = (principal, scope) -> {
            assertTrue(scopeResolved.get(), "Runtime mapping must happen after scope authorization");
            return new RuntimeInvocationIdentity(
                    principal, scope, new RuntimeTenantId("runtime-tenant"),
                    new RuntimeUserId("runtime-user"));
        };

        var resolver = new AuthorizedInvocationContextResolver(
                scopeResolver, new RuntimeIdentityMappingService(runtimeResolver));

        var context = resolver.resolve(
                PRINCIPAL, Optional.of(new PersonalSpaceId("space-1")));

        assertEquals(PRINCIPAL, context.principal());
        assertEquals(SCOPE, context.scope());
        assertEquals("runtime-tenant", context.runtimeIdentity().tenantId().value());
        assertTrue(context.toString().contains("<redacted>"));
        assertTrue(!context.toString().contains("subject-1"));
    }

    @Test
    void doesNotAttemptRuntimeMappingWhenScopeAuthorizationFails() {
        var runtimeMappingAttempted = new AtomicBoolean();
        PersonalSpaceScopeResolver scopeResolver = (principal, requestedSpace) -> {
            throw new PersonalSpaceAccessDeniedException();
        };
        RuntimeIdentityResolver runtimeResolver = (principal, scope) -> {
            runtimeMappingAttempted.set(true);
            return new RuntimeInvocationIdentity(
                    principal, scope, new RuntimeTenantId("tenant"),
                    new RuntimeUserId("user"));
        };

        var resolver = new AuthorizedInvocationContextResolver(
                scopeResolver, new RuntimeIdentityMappingService(runtimeResolver));

        assertThrows(PersonalSpaceAccessDeniedException.class,
                () -> resolver.resolve(PRINCIPAL, Optional.empty()));
        assertTrue(!runtimeMappingAttempted.get());
    }

    @Test
    void rejectsNullScopeResultBeforeRuntimeMapping() {
        var runtimeMappingAttempted = new AtomicBoolean();
        PersonalSpaceScopeResolver scopeResolver = (principal, requestedSpace) -> null;
        RuntimeIdentityResolver runtimeResolver = (principal, scope) -> {
            runtimeMappingAttempted.set(true);
            return null;
        };

        var resolver = new AuthorizedInvocationContextResolver(
                scopeResolver, new RuntimeIdentityMappingService(runtimeResolver));

        assertThrows(PersonalSpaceAccessDeniedException.class,
                () -> resolver.resolve(PRINCIPAL, Optional.empty()));
        assertTrue(!runtimeMappingAttempted.get());
    }

    @Test
    void rejectsNullPrincipalAndRequestedSpaceContainer() {
        var resolver = new AuthorizedInvocationContextResolver(
                (principal, requestedSpace) -> SCOPE,
                new RuntimeIdentityMappingService((principal, scope) ->
                        new RuntimeInvocationIdentity(principal, scope,
                                new RuntimeTenantId("tenant"), new RuntimeUserId("user"))));

        assertThrows(NullPointerException.class,
                () -> resolver.resolve(null, Optional.empty()));
        assertThrows(NullPointerException.class,
                () -> resolver.resolve(PRINCIPAL, null));
    }
}
