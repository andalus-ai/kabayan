package tech.kayys.kabayan.persistence.postgres;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;
import tech.kayys.kabayan.identity.AuthenticatedPrincipal;
import tech.kayys.kabayan.identity.OwnerId;
import tech.kayys.kabayan.identity.PersonalSpaceId;
import tech.kayys.kabayan.identity.PersonalSpaceProvisioningService;
import tech.kayys.kabayan.identity.PersonalSpaceScope;
import tech.kayys.kabayan.session.KabayanSessionId;
import tech.kayys.kabayan.session.RuntimeResourceKind;
import tech.kayys.kabayan.session.RuntimeResourceRef;
import tech.kayys.kabayan.session.RuntimeSessionMapping;
import tech.kayys.kabayan.session.SessionMappingConflictException;

@EnabledIfEnvironmentVariable(named = "KABAYAN_TEST_POSTGRES_URL", matches = ".+")
class PostgresRepositoryIntegrationTest {
    private static DataSource dataSource;
    private JdbcPersonalSpaceAccessRepository accessRepository;
    private JdbcSessionMappingRepository sessionRepository;

    @BeforeAll
    static void migrate() {
        PGSimpleDataSource source = new PGSimpleDataSource();
        source.setURL(System.getenv("KABAYAN_TEST_POSTGRES_URL"));
        source.setUser(System.getenv().getOrDefault("KABAYAN_TEST_POSTGRES_USER", "kabayan"));
        source.setPassword(System.getenv().getOrDefault("KABAYAN_TEST_POSTGRES_PASSWORD", "kabayan"));
        dataSource = source;
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
    }

    @BeforeEach
    void repositories() {
        accessRepository = new JdbcPersonalSpaceAccessRepository(dataSource);
        sessionRepository = new JdbcSessionMappingRepository(dataSource);
    }

    @BeforeEach
    void cleanDatabase() throws Exception {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("delete from kabayan_runtime_session_mapping");
            statement.executeUpdate("delete from kabayan_space_membership");
            statement.executeUpdate("delete from kabayan_personal_space");
            statement.executeUpdate("delete from kabayan_external_identity");
            statement.executeUpdate("delete from kabayan_owner");
        }
    }

    @Test
    void resolvesRequestedAndDefaultSpaceFromOneAuthorizedMembership() throws Exception {
        seedOwner("owner-a", "issuer-a", "subject-a", "space-a", true);
        seedSpace("owner-a", "space-b", false, true);
        var principal = new AuthenticatedPrincipal("issuer-a", "subject-a");

        assertEquals(scope("owner-a", "space-a"),
                accessRepository.findAuthorizedScope(principal, Optional.empty()).orElseThrow());
        assertEquals(scope("owner-a", "space-b"),
                accessRepository.findAuthorizedScope(principal, Optional.of(new PersonalSpaceId("space-b"))).orElseThrow());
    }

    @Test
    void deniesUnknownIdentityCrossOwnerSelectorAndRevokedMembership() throws Exception {
        seedOwner("owner-a", "issuer-a", "subject-a", "space-a", true);
        seedOwner("owner-b", "issuer-b", "subject-b", "space-b", true);
        var principal = new AuthenticatedPrincipal("issuer-a", "subject-a");

        assertTrue(accessRepository.findAuthorizedScope(new AuthenticatedPrincipal("issuer-x", "subject-a"),
                Optional.empty()).isEmpty());
        assertTrue(accessRepository.findAuthorizedScope(principal,
                Optional.of(new PersonalSpaceId("space-b"))).isEmpty());
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("update kabayan_space_membership set active=false where owner_id='owner-a'");
        }
        assertTrue(accessRepository.findAuthorizedScope(principal, Optional.empty()).isEmpty());
    }

    @Test
    void inactiveExternalIdentityIsRejectedOnEveryResolution() throws Exception {
        seedOwner("owner-a", "issuer-a", "subject-a", "space-a", true);
        var principal = new AuthenticatedPrincipal("issuer-a", "subject-a");

        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("update kabayan_external_identity set active=false where issuer='issuer-a' and subject='subject-a'");
        }
        assertTrue(accessRepository.findAuthorizedScope(principal, Optional.empty()).isEmpty());

        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("update kabayan_external_identity set active=true where issuer='issuer-a' and subject='subject-a'");
        }
        assertEquals(scope("owner-a", "space-a"),
                accessRepository.findAuthorizedScope(principal, Optional.empty()).orElseThrow());
    }

    @Test
    void databaseConstraintsPreventAmbiguousDefaultsAndCrossOwnerMembership() throws Exception {
        seedOwner("owner-a", "issuer-a", "subject-a", "space-a", true);
        seedOwner("owner-b", "issuer-b", "subject-b", "space-b", true);

        assertThrows(java.sql.SQLException.class, () -> {
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.executeUpdate("insert into kabayan_personal_space(owner_id,personal_space_id,is_default) values ('owner-a','space-a2',true)");
            }
        });
        assertThrows(java.sql.SQLException.class, () -> {
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.executeUpdate("insert into kabayan_space_membership(owner_id,personal_space_id) values ('owner-a','space-b')");
            }
        });
    }

    @Test
    void sessionMappingIsIdempotentOwnerScopedAndRejectsRebinding() throws Exception {
        seedOwner("owner-a", "issuer-a", "subject-a", "space-a", true);
        seedOwner("owner-b", "issuer-b", "subject-b", "space-b", true);
        var scopeA = scope("owner-a", "space-a");
        var session = new KabayanSessionId("session-1");
        var external = external("runtime-1");
        var first = RuntimeSessionMapping.create(scopeA, session, external, Instant.parse("2026-12-10T00:00:00Z"));

        var created = sessionRepository.createIfAbsent(first);
        var repeated = sessionRepository.createIfAbsent(RuntimeSessionMapping.create(
                scopeA, session, external, Instant.parse("2026-12-10T00:01:00Z")));
        assertEquals(created.mappingId(), repeated.mappingId());
        assertEquals(created, sessionRepository.find(scopeA, session).orElseThrow());
        assertTrue(sessionRepository.find(scope("owner-b", "space-b"), session).isEmpty());
        assertThrows(SessionMappingConflictException.class, () -> sessionRepository.createIfAbsent(
                RuntimeSessionMapping.create(scopeA, session, external("runtime-2"), Instant.now())));
        assertThrows(SessionMappingConflictException.class, () -> sessionRepository.createIfAbsent(
                RuntimeSessionMapping.create(scopeA, new KabayanSessionId("session-2"), external, Instant.now())));
        assertTrue(sessionRepository.delete(scopeA, session));
        assertFalse(sessionRepository.delete(scopeA, session));
    }

    @Test
    void concurrentIdenticalCreatesConvergeOnOneMapping() throws Exception {
        seedOwner("owner-a", "issuer-a", "subject-a", "space-a", true);
        var scope = scope("owner-a", "space-a");
        var session = new KabayanSessionId("concurrent-session");
        var external = external("concurrent-runtime");
        try (var executor = Executors.newFixedThreadPool(8)) {
            var tasks = java.util.stream.IntStream.range(0, 16)
                    .<Callable<UUID>>mapToObj(i -> () -> sessionRepository.createIfAbsent(
                            RuntimeSessionMapping.create(scope, session, external, Instant.now())).mappingId())
                    .toList();
            var ids = executor.invokeAll(tasks).stream().map(future -> {
                try { return future.get(); } catch (Exception exception) { throw new RuntimeException(exception); }
            }).toList();
            assertEquals(1, ids.stream().distinct().count());
        }
    }


    @Test
    void firstLoginProvisioningCreatesOwnerDefaultSpaceAndMembershipIdempotently() throws Exception {
        var principal = new AuthenticatedPrincipal("issuer-new", "subject-new");
        var service = new PersonalSpaceProvisioningService(
                new JdbcPersonalSpaceProvisioningRepository(dataSource));

        var first = service.ensureProvisioned(principal);
        var repeated = service.ensureProvisioned(principal);

        assertEquals(first, repeated);
        assertEquals(first, accessRepository.findAuthorizedScope(principal, Optional.empty()).orElseThrow());
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("""
                     select count(*) from kabayan_external_identity
                      where issuer = ? and subject = ?
                     """)) {
            statement.setString(1, principal.issuer());
            statement.setString(2, principal.subject());
            try (var result = statement.executeQuery()) {
                assertTrue(result.next());
                assertEquals(1, result.getInt(1));
            }
        }
    }

    @Test
    void provisioningNeverRebindsAnExistingPrincipal() throws Exception {
        seedOwner("owner-existing", "issuer-existing", "subject-existing", "space-existing", true);
        var principal = new AuthenticatedPrincipal("issuer-existing", "subject-existing");
        var service = new PersonalSpaceProvisioningService(
                new JdbcPersonalSpaceProvisioningRepository(dataSource));

        var provisioned = service.ensureProvisioned(principal);

        assertEquals(scope("owner-existing", "space-existing"), provisioned);
        assertEquals(provisioned, accessRepository.findAuthorizedScope(principal, Optional.empty()).orElseThrow());
    }

    @Test
    void concurrentFirstLoginProvisioningConvergesOnOneDefaultSpace() throws Exception {
        var principal = new AuthenticatedPrincipal("issuer-concurrent", "subject-concurrent");
        var service = new PersonalSpaceProvisioningService(
                new JdbcPersonalSpaceProvisioningRepository(dataSource));
        try (var executor = Executors.newFixedThreadPool(8)) {
            var tasks = java.util.stream.IntStream.range(0, 12)
                    .<Callable<PersonalSpaceScope>>mapToObj(i -> () -> service.ensureProvisioned(principal))
                    .toList();
            var scopes = executor.invokeAll(tasks).stream().map(future -> {
                try { return future.get(); } catch (Exception exception) { throw new RuntimeException(exception); }
            }).toList();
            assertEquals(1, scopes.stream().distinct().count());
            assertEquals(scopes.getFirst(),
                    accessRepository.findAuthorizedScope(principal, Optional.empty()).orElseThrow());
        }
    }

    @Test
    void inactiveIdentityCannotBeSilentlyProvisionedAgain() throws Exception {
        seedOwner("owner-inactive", "issuer-inactive", "subject-inactive", "space-inactive", true);
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("update kabayan_external_identity set active=false where issuer='issuer-inactive'");
        }
        var service = new PersonalSpaceProvisioningService(
                new JdbcPersonalSpaceProvisioningRepository(dataSource));

        assertThrows(IllegalStateException.class,
                () -> service.ensureProvisioned(new AuthenticatedPrincipal("issuer-inactive", "subject-inactive")));
        assertTrue(accessRepository.findAuthorizedScope(
                new AuthenticatedPrincipal("issuer-inactive", "subject-inactive"), Optional.empty()).isEmpty());
    }

    private void seedOwner(String owner, String issuer, String subject, String space, boolean defaultSpace) throws Exception {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("insert into kabayan_owner(owner_id) values ('" + owner + "')");
        }
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("insert into kabayan_external_identity(issuer,subject,owner_id) values ('"
                    + issuer + "','" + subject + "','" + owner + "')");
            statement.executeUpdate("insert into kabayan_personal_space(owner_id,personal_space_id,is_default) values ('"
                    + owner + "','" + space + "'," + defaultSpace + ")");
            statement.executeUpdate("insert into kabayan_space_membership(owner_id,personal_space_id) values ('"
                    + owner + "','" + space + "')");
        }
    }

    private void seedSpace(String owner, String space, boolean defaultSpace, boolean active) throws Exception {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.executeUpdate("insert into kabayan_personal_space(owner_id,personal_space_id,is_default) values ('"
                    + owner + "','" + space + "'," + defaultSpace + ")");
            statement.executeUpdate("insert into kabayan_space_membership(owner_id,personal_space_id,active) values ('"
                    + owner + "','" + space + "'," + active + ")");
        }
    }

    private static PersonalSpaceScope scope(String owner, String space) {
        return new PersonalSpaceScope(new OwnerId(owner), new PersonalSpaceId(space));
    }

    private static RuntimeResourceRef external(String id) {
        return new RuntimeResourceRef("andalus", RuntimeResourceKind.PROJECT_SESSION, id, "test");
    }
}
