# ADR 0006 — PostgreSQL persistence adapter

- **Status:** Accepted
- **Date:** 2026-12-10
- **Owners:** Kabayan

## Context

Kabayan core defines two persistence ports relevant to the M1 hosted foundation: atomic principal-to-personal-space authorization through `PersonalSpaceAccessRepository.findAuthorizedScope`, and owner-scoped Kabayan-to-Runtime session mapping through `SessionMappingRepository`. Hosted deployments need durable PostgreSQL storage while local-first deployments must remain free to provide another adapter.

## Decision

1. Keep `kabayan-core` as a standalone Java artifact with no JDBC, PostgreSQL or Flyway dependencies.
2. Implement hosted persistence in the separately built `persistence-postgres` Maven project. It depends on the installed core artifact.
3. Use JDBC/`DataSource` and Flyway; defer ORM adoption until domain/query complexity justifies it.
4. Resolve identity, requested/default space and active membership in one SQL statement. The result is either one authorized `PersonalSpaceScope` or empty; do not expose intermediate owner resolution.
5. Rely on database uniqueness for the one-default-space invariant. The adapter still fails closed if the query unexpectedly returns multiple rows.
6. Create session mappings with `INSERT ... ON CONFLICT DO NOTHING`, then read the mapping within the same connection. Return the existing row only for an identical external Runtime reference; treat rebinds and external-reference collisions as conflicts.
7. Scope all mapping reads, writes and deletes by owner ID, personal-space ID and Kabayan session ID.
8. Run PostgreSQL integration tests against a PostgreSQL service in CI. Local runs without a configured test database may skip the integration class; CI configures the service and requires all integration tests to execute.
9. Keep account provisioning, credential verification, membership administration, service/API wiring and production database operations outside this adapter increment.

## Consequences

- The core remains deployment- and database-neutral.
- Hosted deployments can use PostgreSQL; local-first deployments can implement the same ports with embedded storage.
- The adapter module is independently verifiable after installing the core artifact.
- The migration and JDBC repositories are production-oriented building blocks, not a complete identity/account service.

## Security and operations

- Use a least-privilege runtime database role and separate migration credentials.
- Runtime role must not be able to alter schema.
- Never log issuer/subject, credentials or personal content.
- Membership is checked on every scope resolution; consequential long-running actions must re-check authorization.
- Define retention, backup, restore and deletion operations before storing production personal data.
