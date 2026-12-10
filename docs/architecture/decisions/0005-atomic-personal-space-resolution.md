# ADR 0005 — Atomic personal-space resolution

- **Status:** Accepted
- **Date:** 2026-12-10
- **Owners:** Kabayan

## Context

The initial access repository exposed three independent reads: resolve a principal to an owner, select the requested or default personal space, and check current membership. The resolver composed those reads into one authorization decision.

A concurrent identity-link change, default-space change or membership revocation could occur between reads. Each read might be individually valid while the combined result did not represent one consistent authorization state. An Optional default-space lookup also cannot distinguish no default from multiple defaults unless the adapter enforces uniqueness.

## Decision

Replace the three-read repository contract with one operation:

    findAuthorizedScope(principal, requestedSpace)

The repository implementation is responsible for:
1. Resolving the canonical owner from the complete (issuer, subject) principal key.
2. Selecting the explicitly requested space, or the one configured default when no space is requested.
3. Checking current owner membership/authorization for that space.
4. Returning a PersonalSpaceScope only when all checks succeed against one consistent view of the data.

Return empty for unknown principals, absent or ambiguous defaults, inactive/revoked membership and unauthorized selections. Never select an arbitrary default. Implementations should use one database statement where practical, otherwise a transaction/isolation strategy that provides equivalent consistency. The domain resolver translates an empty result to the same access-denied outcome to avoid leaking cross-owner resource existence.

## Consequences

- The core remains persistence- and framework-neutral.
- Database adapters can optimize the complete operation and define their transaction semantics without exposing intermediate owner or membership lookups.
- The test-only in-memory implementation exercises the contract; it is not a production adapter.
- PostgreSQL migrations, uniqueness constraints, transaction isolation and concurrent revocation tests remain part of the future hosted persistence adapter.
- Local-first storage must implement the same atomic contract.
- This is a Kabayan internal port change; it does not require changes to Andalus, ARIP or external wire protocols.

## Required adapter tests

- Full issuer/subject identity mapping and issuer-collision isolation.
- Explicit space selector cannot cross owner boundaries.
- Missing and ambiguous defaults fail closed.
- Revoked/inactive membership fails on the next resolution.
- Concurrent membership revocation and scope resolution obey documented transaction semantics.
- Repeated resolution never relies on a stale authorization cache.
