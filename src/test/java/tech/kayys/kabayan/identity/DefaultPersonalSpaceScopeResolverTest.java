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
    void resolvesConfiguredDefaultSpaceAtomically() {
        var repository = new InMemoryAccessRepository();
        repository.register(ALICE, "owner-alice", "space-alice");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertEquals(scope("owner-alice", "space-alice"),
                resolver.resolve(ALICE, Optional.empty()));
        assertEquals(1, repository.resolutionCalls);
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
    void rejectsMissingDefaultSpace() {
        var repository = new InMemoryAccessRepository();
        repository.registerWithoutDefault(ALICE, "owner-alice");
        var resolver = new DefaultPersonalSpaceScopeResolver(repository);

        assertThrows(PersonalSpaceAccessDeniedException.class,
                () -> resolver.resolve(ALICE, Optional.empty()));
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
        private int resolutionCalls;

        void register(AuthenticatedPrincipal principal, String owner, String defaultSpace) {
            OwnerId ownerId = new OwnerId(owner);
            PersonalSpaceId spaceId = new PersonalSpaceId(defaultSpace);
            owners.put(principal, ownerId);
            defaults.put(ownerId, spaceId);
            memberships.add(new Membership(ownerId, spaceId));
        }

        void registerWithoutDefault(AuthenticatedPrincipal principal, String owner) {
            owners.put(principal, new OwnerId(owner));
        }

        void grant(String owner, String space) {
            memberships.add(new Membership(new OwnerId(owner), new PersonalSpaceId(space)));
        }

        void revoke(String owner, String space) {
            memberships.remove(new Membership(new OwnerId(owner), new PersonalSpaceId(space)));
        }

        @Override
        public Optional<PersonalSpaceScope> findAuthorizedScope(
                AuthenticatedPrincipal principal,
                Optional<PersonalSpaceId> requestedSpace) {
            resolutionCalls++;
            OwnerId ownerId = owners.get(principal);
            if (ownerId == null) {
                return Optional.empty();
            }

            PersonalSpaceId spaceId = requestedSpace.orElse(defaults.get(ownerId));
            if (spaceId == null || !memberships.contains(new Membership(ownerId, spaceId))) {
                return Optional.empty();
            }
            return Optional.of(new PersonalSpaceScope(ownerId, spaceId));
        }
    }

    private record Membership(OwnerId ownerId, PersonalSpaceId personalSpaceId) {
    }
}
