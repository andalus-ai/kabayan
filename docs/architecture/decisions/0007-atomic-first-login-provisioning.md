# ADR 0007 — Atomic first-login account provisioning

- **Status:** Accepted
- **Date:** 2026-12-14
- **Owners:** Kabayan

## Context

M1 now has a trusted identity value, atomic principal-to-space authorization and a PostgreSQL persistence adapter. It still lacks a safe first-login lifecycle. Without an explicit provisioning contract, adapters could create owners, identity links, default spaces and memberships in separate operations, leaving partial accounts or allowing retries to rebind an external identity.

Authentication and provisioning are distinct: an AuthenticatedPrincipal is valid only when created by trusted application-edge code after credential verification. Constructing the value does not authenticate a caller.

## Decision

1. Add a core PersonalSpaceProvisioningService and persistence port. The service accepts only a verified principal and generates opaque candidate owner/space identifiers internally.
2. The repository exposes one atomic ensureDefaultSpace operation. It creates the owner, links the full (issuer, subject) identity, creates one default personal space and grants initial active membership in a single transaction.
3. The unique external-identity key arbitrates concurrent first logins. Repeated calls return the existing canonical default scope; they never reassign an identity to newly generated candidate identifiers.
4. Existing inactive identities, missing/inactive default membership and ambiguous default-space state fail closed. Provisioning is not an identity recovery, relinking, membership administration or credential-verification mechanism.
5. The PostgreSQL adapter uses the existing schema and transaction boundary. No Kabayan-specific behavior is added to Andalus or ARIP.

## Transaction outline

```mermaid
sequenceDiagram
    participant Edge as Trusted authentication edge
    participant Service as Provisioning service
    participant Repo as PostgreSQL repository
    participant DB as PostgreSQL

    Edge->>Edge: Verify credentials
    Edge->>Service: AuthenticatedPrincipal
    Service->>Service: Generate candidate owner and space IDs
    Service->>Repo: ensureDefaultSpace(principal, candidates)
    Repo->>DB: Begin transaction
    Repo->>DB: Insert candidate owner
    Repo->>DB: Insert identity ON CONFLICT DO NOTHING
    Repo->>DB: Lock and resolve canonical identity owner
    alt New identity
        Repo->>DB: Insert default space and active membership
    else Existing identity
        Repo->>DB: Remove unused candidate owner
        Repo->>DB: Resolve existing active default scope
    end
    Repo->>DB: Commit
    Repo-->>Service: Canonical PersonalSpaceScope
    Service-->>Edge: Provisioned scope
```

## Consequences

- First-login provisioning is idempotent and concurrency-safe at the external identity uniqueness boundary.
- Candidate IDs are never accepted from an untrusted request as proof of ownership.
- Core remains free of JDBC, PostgreSQL, Flyway and HTTP dependencies.
- The PostgreSQL adapter owns transaction and SQL details; local-first adapters must implement the same port semantics.
- Existing account repair, identity linking/unlinking, multi-space creation, membership administration and authentication provider integrations remain separate future workflows.

## Security and operational requirements

- Only trusted edge code may call provisioning after successful credential verification.
- Never expose candidate owner/space IDs as caller-controlled authorization inputs.
- Never rebind an existing (issuer, subject) pair during retry or collision handling.
- Do not log raw identity subjects or credentials.
- Use a least-privilege runtime database role and separate migration credentials.
- Audit provisioning outcomes without logging credentials or personal content.
- A database failure rolls back the owner, identity, space and membership changes together.
