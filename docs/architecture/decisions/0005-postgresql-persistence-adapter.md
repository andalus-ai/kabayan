# ADR 0005 — PostgreSQL persistence adapter boundary

- **Status:** Accepted
- **Date:** 2026-12-10
- **Owners:** Kabayan

## Context

M1 has provider-neutral ports for principal-to-owner/personal-space authorization and Kabayan-to-Runtime session mappings. The first hosted persistence target is PostgreSQL, while the domain core must remain usable by local-first deployments without a server database dependency.

## Decision

1. Keep kabayan-core as the existing standalone Java artifact and place PostgreSQL implementation in an independently built persistence-postgres Maven project.
2. The adapter depends on the installed core artifact; core has no JDBC, PostgreSQL or Flyway dependency.
3. Use JDBC and DataSource at the adapter boundary. Do not introduce an ORM until query complexity or aggregate lifecycle demonstrates a need.
4. Use Flyway migrations for schema evolution.
5. Identify external principals by the complete (issuer, subject) pair. Membership and default-space reads must always be owner-scoped.
6. Enforce one default space per owner and uniqueness of both the scoped Kabayan session and its external Runtime session reference in PostgreSQL.
7. Session creation must use a database uniqueness constraint and INSERT ... ON CONFLICT rather than a read-before-write sequence. Repeating an identical link returns the persisted mapping; rebinding or reusing an external reference for another mapping is a conflict.
8. The adapter does not create owners, identities, spaces or memberships. Those lifecycle commands belong to a future trusted account-provisioning service; schema writes must be performed by trusted application code, never by caller-provided IDs.

## Consequences

- Core remains framework- and database-neutral.
- Hosted deployments can compose JDBC repositories with the existing resolver and session service.
- Local-first deployments can provide another adapter without changing domain contracts.
- PostgreSQL migrations and adapter integration tests are separate from core unit tests.
- Identity provisioning, membership administration, credential verification, HTTP APIs and a local embedded adapter remain out of scope.

## Security and operational requirements

- Database access uses a least-privilege application role; migration credentials are separate from runtime credentials.
- Runtime application role should not be able to alter schema or bypass application authorization.
- Never log issuer/subject, bearer credentials or personal-space content.
- Database errors must not be returned verbatim to untrusted callers.
- Membership is checked on each scope resolution; revocation takes effect on the next resolution. Existing long-running work must independently re-check authorization before consequential actions.
- Backups, retention, deletion and restore procedures must be defined before production personal data is stored.

## Compatibility

This is an additive adapter. No Andalus, ARIP or core public contract changes are required.
