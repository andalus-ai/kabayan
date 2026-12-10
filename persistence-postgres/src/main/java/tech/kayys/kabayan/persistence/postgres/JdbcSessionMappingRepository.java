package tech.kayys.kabayan.persistence.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import tech.kayys.kabayan.identity.PersonalSpaceScope;
import tech.kayys.kabayan.session.KabayanSessionId;
import tech.kayys.kabayan.session.RuntimeResourceKind;
import tech.kayys.kabayan.session.RuntimeResourceRef;
import tech.kayys.kabayan.session.RuntimeSessionMapping;
import tech.kayys.kabayan.session.SessionMappingConflictException;
import tech.kayys.kabayan.session.SessionMappingRepository;

/**
 * JDBC implementation whose uniqueness constraints arbitrate concurrent
 * creators. Every read/write/delete includes owner and personal-space scope.
 */
public final class JdbcSessionMappingRepository implements SessionMappingRepository {
    private static final String SELECT = """
            select mapping_id, provider, resource_kind, resource_id, environment,
                   created_at, updated_at, revision
              from kabayan_runtime_session_mapping
             where owner_id = ? and personal_space_id = ? and kabayan_session_id = ?
            """;
    private static final String INSERT = """
            insert into kabayan_runtime_session_mapping
                (mapping_id, owner_id, personal_space_id, kabayan_session_id,
                 provider, resource_kind, resource_id, environment,
                 created_at, updated_at, revision)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            on conflict do nothing
            """;
    private final DataSource dataSource;

    public JdbcSessionMappingRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    @Override
    public Optional<RuntimeSessionMapping> find(PersonalSpaceScope scope, KabayanSessionId sessionId) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(sessionId, "sessionId");
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT)) {
            bindScope(statement, scope, sessionId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result, scope, sessionId)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw persistenceFailure("find Runtime session mapping", exception);
        }
    }

    @Override
    public RuntimeSessionMapping createIfAbsent(RuntimeSessionMapping mapping) {
        Objects.requireNonNull(mapping, "mapping");
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(INSERT)) {
                statement.setObject(1, mapping.mappingId());
                statement.setString(2, mapping.scope().ownerId().value());
                statement.setString(3, mapping.scope().personalSpaceId().value());
                statement.setString(4, mapping.kabayanSessionId().value());
                statement.setString(5, mapping.runtimeSession().provider());
                statement.setString(6, mapping.runtimeSession().kind().name());
                statement.setString(7, mapping.runtimeSession().resourceId());
                statement.setString(8, mapping.runtimeSession().environment());
                statement.setTimestamp(9, Timestamp.from(mapping.createdAt()));
                statement.setTimestamp(10, Timestamp.from(mapping.updatedAt()));
                statement.setLong(11, mapping.revision());
                statement.executeUpdate();
            }
            Optional<RuntimeSessionMapping> persisted =
                    findOn(connection, mapping.scope(), mapping.kabayanSessionId());
            if (persisted.isEmpty()) {
                // The external Runtime reference may already belong to another
                // Kabayan session in this personal space.
                throw new SessionMappingConflictException();
            }
            RuntimeSessionMapping existing = persisted.get();
            if (!existing.runtimeSession().equals(mapping.runtimeSession())) {
                throw new SessionMappingConflictException();
            }
            return existing;
        } catch (SQLException exception) {
            throw persistenceFailure("create Runtime session mapping", exception);
        }
    }

    @Override
    public boolean delete(PersonalSpaceScope scope, KabayanSessionId sessionId) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(sessionId, "sessionId");
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     delete from kabayan_runtime_session_mapping
                      where owner_id = ? and personal_space_id = ? and kabayan_session_id = ?
                     """)) {
            bindScope(statement, scope, sessionId);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw persistenceFailure("delete Runtime session mapping", exception);
        }
    }

    private Optional<RuntimeSessionMapping> findOn(Connection connection, PersonalSpaceScope scope,
                                                    KabayanSessionId sessionId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT)) {
            bindScope(statement, scope, sessionId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result, scope, sessionId)) : Optional.empty();
            }
        }
    }

    private static RuntimeSessionMapping map(ResultSet result, PersonalSpaceScope scope,
                                             KabayanSessionId sessionId) throws SQLException {
        RuntimeResourceRef external = new RuntimeResourceRef(
                result.getString("provider"),
                RuntimeResourceKind.valueOf(result.getString("resource_kind")),
                result.getString("resource_id"),
                result.getString("environment"));
        Instant created = result.getTimestamp("created_at").toInstant();
        Instant updated = result.getTimestamp("updated_at").toInstant();
        return new RuntimeSessionMapping(result.getObject("mapping_id", UUID.class), scope,
                sessionId, external, created, updated, result.getLong("revision"));
    }

    private static void bindScope(PreparedStatement statement, PersonalSpaceScope scope,
                                  KabayanSessionId sessionId) throws SQLException {
        statement.setString(1, scope.ownerId().value());
        statement.setString(2, scope.personalSpaceId().value());
        statement.setString(3, sessionId.value());
    }

    private static IllegalStateException persistenceFailure(String operation, SQLException cause) {
        return new IllegalStateException("Unable to " + operation, cause);
    }
}
