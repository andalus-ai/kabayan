package tech.kayys.kabayan.persistence.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import javax.sql.DataSource;
import tech.kayys.kabayan.identity.AuthenticatedPrincipal;
import tech.kayys.kabayan.identity.OwnerId;
import tech.kayys.kabayan.identity.PersonalSpaceId;
import tech.kayys.kabayan.identity.PersonalSpaceProvisioningRepository;
import tech.kayys.kabayan.identity.PersonalSpaceScope;

/**
 * PostgreSQL transaction implementing idempotent first-login provisioning.
 * The unique (issuer, subject) identity key arbitrates concurrent first logins.
 */
public final class JdbcPersonalSpaceProvisioningRepository implements PersonalSpaceProvisioningRepository {
    private final DataSource dataSource;

    public JdbcPersonalSpaceProvisioningRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    @Override
    public PersonalSpaceScope ensureDefaultSpace(
            AuthenticatedPrincipal principal, OwnerId candidateOwnerId, PersonalSpaceId candidateSpaceId) {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(candidateOwnerId, "candidateOwnerId");
        Objects.requireNonNull(candidateSpaceId, "candidateSpaceId");

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                boolean ownerCreated = insertOwner(connection, candidateOwnerId);
                boolean identityCreated = insertIdentityIfAbsent(connection, principal, candidateOwnerId);
                OwnerId canonicalOwner = lockIdentityOwner(connection, principal);

                if (!identityCreated || !canonicalOwner.equals(candidateOwnerId)) {
                    if (ownerCreated) {
                        deleteUnusedCandidateOwner(connection, candidateOwnerId);
                    }
                    PersonalSpaceScope existing = findActiveDefaultScope(connection, canonicalOwner);
                    connection.commit();
                    return existing;
                }

                insertDefaultSpace(connection, canonicalOwner, candidateSpaceId);
                insertInitialMembership(connection, canonicalOwner, candidateSpaceId);
                PersonalSpaceScope created = new PersonalSpaceScope(canonicalOwner, candidateSpaceId);
                connection.commit();
                return created;
            } catch (RuntimeException | SQLException failure) {
                rollback(connection, failure);
                throw failure;
            }
        } catch (SQLException exception) {
            throw persistenceFailure("provision personal space", exception);
        }
    }

    private static boolean insertOwner(Connection connection, OwnerId ownerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into kabayan_owner(owner_id) values (?) on conflict do nothing
                returning owner_id
                """)) {
            statement.setString(1, ownerId.value());
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static boolean insertIdentityIfAbsent(
            Connection connection, AuthenticatedPrincipal principal, OwnerId ownerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into kabayan_external_identity(issuer, subject, owner_id)
                values (?, ?, ?) on conflict (issuer, subject) do nothing
                """)) {
            statement.setString(1, principal.issuer());
            statement.setString(2, principal.subject());
            statement.setString(3, ownerId.value());
            return statement.executeUpdate() == 1;
        }
    }

    private static OwnerId lockIdentityOwner(Connection connection, AuthenticatedPrincipal principal)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                select owner_id from kabayan_external_identity
                 where issuer = ? and subject = ? and active = true
                 for update
                """)) {
            statement.setString(1, principal.issuer());
            statement.setString(2, principal.subject());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("Verified principal has no active identity mapping");
                }
                return new OwnerId(result.getString("owner_id"));
            }
        }
    }

    private static void deleteUnusedCandidateOwner(Connection connection, OwnerId ownerId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                delete from kabayan_owner o
                 where o.owner_id = ?
                   and not exists (
                       select 1 from kabayan_external_identity i where i.owner_id = o.owner_id
                   )
                """)) {
            statement.setString(1, ownerId.value());
            statement.executeUpdate();
        }
    }

    private static void insertDefaultSpace(
            Connection connection, OwnerId ownerId, PersonalSpaceId spaceId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into kabayan_personal_space(owner_id, personal_space_id, is_default)
                values (?, ?, true)
                """)) {
            statement.setString(1, ownerId.value());
            statement.setString(2, spaceId.value());
            statement.executeUpdate();
        }
    }

    private static void insertInitialMembership(
            Connection connection, OwnerId ownerId, PersonalSpaceId spaceId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                insert into kabayan_space_membership(owner_id, personal_space_id, active)
                values (?, ?, true)
                """)) {
            statement.setString(1, ownerId.value());
            statement.setString(2, spaceId.value());
            statement.executeUpdate();
        }
    }

    private static PersonalSpaceScope findActiveDefaultScope(Connection connection, OwnerId ownerId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                select s.personal_space_id
                  from kabayan_personal_space s
                  join kabayan_space_membership m
                    on m.owner_id = s.owner_id and m.personal_space_id = s.personal_space_id
                 where s.owner_id = ? and s.is_default = true and m.active = true
                 limit 2
                """)) {
            statement.setString(1, ownerId.value());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new IllegalStateException("Existing account has no active default personal space");
                }
                PersonalSpaceId spaceId = new PersonalSpaceId(result.getString("personal_space_id"));
                if (result.next()) {
                    throw new IllegalStateException("Existing account has ambiguous default personal spaces");
                }
                return new PersonalSpaceScope(ownerId, spaceId);
            }
        }
    }

    private static void rollback(Connection connection, Throwable failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    private static IllegalStateException persistenceFailure(String operation, SQLException cause) {
        return new IllegalStateException("Unable to " + operation, cause);
    }
}
