package tech.kayys.kabayan.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DefaultPersonalSpaceScopeResolverTest {

    private static final AuthenticatedPrincipal ALICE =
            new AuthenticatedPrincipal("https://identity.example", "alice");
    private static final AuthenticatedPrincipal BOB =
            new AuthenticatedPrincipal("https://identity.example", "bob");
    private static final AuthenticatedPrincipal OTHER_ISSUER_ALICE =
            new AuthenticatedPrincipal("https://other-identity.example", "alice");

    @Test
    void resolvesConfiguredDefaultSpaceAndChecksMembership() {
        var repository = new InMemoryAccessRepository();
        repository.register(ALICE, "owner-alice", "space-alice");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertEquals(scope("owner-alice", "space-alice"),
                resolver.resolve(ALICE, Optional.empty()));
        assertEquals(1, repository.authorizationChecks);
    }

    @Test
    void resolvesExplicitAuthorizedSpace() {
        var repository = new InMemoryAccessRepository();
        repository.register(ALICE, "owner-alice", "space-default");
        repository.grant("owner-alice", "space-shared");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertEquals(scope("owner-alice", "space-shared"),
                resolver.resolve(ALICE, Optional.of(new PersonalSpaceId("space-shared"))));
    }

    @Test
    void rejectsUnknownPrincipal() {
        var resolver = new DefaultPersonalSpaceScopeResolver(new InMemoryAccessRepository());

        assertThrows(PersonalSpaceAccessDeniedException.class,
                () -> resolver.resolve(ALICE, Optional.empty()));
    }

    @Test
    void rejectsExplicitSpaceNotAuthorizedForResolvedOwner() {
        var repository = new InMemoryAccessRepository();
        repository.register(ALICE, "owner-alice", "space-alice");
        repository.register(BOB, "owner-bob", "space-bob");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertThrows(PersonalSpaceAccessDeniedException.class,
                () -> resolver.resolve(ALICE, Optional.of(new PersonalSpaceId("space-bob"))));
    }

    @Test
    void rejectsDefaultSpaceWhenMembershipHasBeenRevoked() {
        var repository = new InMemoryAccessRepository();
        repository.register(ALICE, "owner-alice", "space-alice");
        repository.revoke("owner-alice", "space-alice");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertThrows(PersonalSpaceAccessDeniedException.class,
                () -> resolver.resolve(ALICE, Optional.empty()));
    }

    @Test
    void issuerAndSubjectTogetherIdentifyPrincipal() {
        var repository = new InMemoryAccessRepository();
        repository.register(ALICE, "owner-alice", "space-alice");
        repository.register(OTHER_ISSUER_ALICE, "owner-other-alice", "space-other");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertEquals(scope("owner-other-alice", "space-other"),
                resolver.resolve(OTHER_ISSUER_ALICE, Optional.empty()));
    }

    @Test
    void rejectsNullPrincipalAndRequestedSpaceContainer() {
        var resolver = new DefaultPersonalSpaceScopeResolver(new InMemoryAccessRepository());

        assertThrows(NullPointerException.class, () -> resolver.resolve(null, Optional.empty()));
        assertThrows(NullPointerException.class, () -> resolver.resolve(ALICE, null));
    }

    private static PersonalSpaceScope scope(String owner, String space) {
        return new PersonalSpaceScope(new OwnerId(owner), new PersonalSpaceId(space));
    }

    private static final class InMemoryAccessRepository implements PersonalSpaceAccessRepository {
        private final Map<AuthenticatedPrincipal, OwnerId> owners = new HashMap<>();
        private final Map<OwnerId, PersonalSpaceId> defaults = new HashMap<>();
        private final Set<Membership> memberships = new HashSet<>();
        private int authorizationChecks;

        void register(AuthenticatedPrincipal principal, String owner, String defaultSpace) {
            OwnerId ownerId = new OwnerId(owner);
            PersonalSpaceId spaceId = new PersonalSpaceId(defaultSpace);
            owners.put(principal, ownerId);
            defaults.put(ownerId, spaceId);
            memberships.add(new Membership(ownerId, spaceId));
        }

        void grant(String owner, String space) {
            memberships.add(new Membership(new OwnerId(owner), new PersonalSpaceId(space)));
        }

        void revoke(String owner, String space) {
            memberships.remove(new Membership(new OwnerId(owner), new PersonalSpaceId(space)));
        }

        @Override
        public Optional<OwnerId> findOwner(AuthenticatedPrincipal principal) {
            return Optional.ofNullable(owners.get(principal));
        }

        @Override
        public Optional<PersonalSpaceId> findDefaultPersonalSpace(OwnerId ownerId) {
            return Optional.ofNullable(defaults.get(ownerId));
        }

        @Override
        public boolean isAuthorized(OwnerId ownerId, PersonalSpaceId personalSpaceId) {
            authorizationChecks++;
            return memberships.contains(new Membership(ownerId, personalSpaceId));
        }
    }

    private record Membership(OwnerId ownerId, PersonalSpaceId personalSpaceId) {
    }
}
