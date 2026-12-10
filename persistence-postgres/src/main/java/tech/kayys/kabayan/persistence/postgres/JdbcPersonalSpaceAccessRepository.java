package tech.kayys.kabayan.persistence.postgres;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Optional;
import javax.sql.DataSource;
import tech.kayys.kabayan.identity.AuthenticatedPrincipal;
import tech.kayys.kabayan.identity.OwnerId;
import tech.kayys.kabayan.identity.PersonalSpaceAccessRepository;
import tech.kayys.kabayan.identity.PersonalSpaceId;
import tech.kayys.kabayan.identity.PersonalSpaceScope;

/**
 * Resolves identity, requested/default space and active membership in one SQL
 * statement so all authorization predicates observe one PostgreSQL snapshot.
 */
public final class JdbcPersonalSpaceAccessRepository implements PersonalSpaceAccessRepository {
    private static final String RESOLVE_SCOPE = """
            select s.owner_id, s.personal_space_id
              from kabayan_external_identity i
              join kabayan_personal_space s on s.owner_id = i.owner_id
              join kabayan_space_membership m
                on m.owner_id = s.owner_id and m.personal_space_id = s.personal_space_id
             where i.issuer = ? and i.subject = ? and i.active = true
               and m.active = true
               and ((? is not null and s.personal_space_id = ?)
                    or (? is null and s.is_default = true))
             order by s.personal_space_id
             limit 2
            """;

    private final DataSource dataSource;

    public JdbcPersonalSpaceAccessRepository(DataSource dataSource) {
        this.dataSource = Objects.requireNonNull(dataSource, "dataSource");
    }

    @Override
    public Optional<PersonalSpaceScope> findAuthorizedScope(
            AuthenticatedPrincipal principal, Optional<PersonalSpaceId> requestedSpace) {
        Objects.requireNonNull(principal, "principal");
        Objects.requireNonNull(requestedSpace, "requestedSpace");
        String requestedId = requestedSpace.map(PersonalSpaceId::value).orElse(null);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(RESOLVE_SCOPE)) {
            statement.setString(1, principal.issuer());
            statement.setString(2, principal.subject());
            statement.setString(3, requestedId);
            statement.setString(4, requestedId);
            statement.setString(5, requestedId);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                PersonalSpaceScope scope = new PersonalSpaceScope(
                        new OwnerId(result.getString("owner_id")),
                        new PersonalSpaceId(result.getString("personal_space_id")));
                // Fail closed if corrupted or externally modified data violates
                // the unique-default invariant instead of selecting arbitrarily.
                return result.next() ? Optional.empty() : Optional.of(scope);
            }
        } catch (SQLException exception) {
            throw persistenceFailure("resolve authorized personal-space scope", exception);
        }
    }

    private static IllegalStateException persistenceFailure(String operation, SQLException cause) {
        return new IllegalStateException("Unable to " + operation, cause);
    }
}
