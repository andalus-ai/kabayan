# ADR 0002 — Deployment modes and trusted identity boundary

- **Status:** Accepted
- **Date:** 2026-11-30
- **Owners:** Kabayan

## Context

Kabayan must support a personal deployment without constraining future hosted or team deployments. The product also needs a clear boundary between an authenticated caller and the owner/personal-space scope used by domain services.

The initial M1 core deliberately has no HTTP server, identity-provider dependency or production persistence adapter. Choosing one deployment topology or authentication vendor inside the domain core would couple the product prematurely and make local-first operation harder.

## Decision

1. Keep the Kabayan domain/core artifact framework- and deployment-neutral.
2. Support two deployment profiles through adapters:
   - **Local-first:** a single-user installation with a locally trusted application boundary and local durable storage.
   - **Hosted/server:** authenticated multi-user service with explicit owner/personal-space authorization and shared durable storage.
3. Design the first shared/server persistence adapter for PostgreSQL. This is an adapter choice, not a domain dependency or a requirement for local installations.
4. Keep local persistence replaceable; evaluate SQLite or another embedded store when implementing the local adapter. Do not add a second database dependency to the core pre-emptively.
5. Authentication adapters verify credentials and produce an AuthenticatedPrincipal identified by the (issuer, subject) pair. They must not forward bearer tokens into domain services.
6. A PersonalSpaceScopeResolver maps that principal plus an optional requested space to an authorized PersonalSpaceScope. It selects a default space when none is requested and fails closed for unauthorized selections.
7. PersonalSpaceAccessRepository exposes this as one logical atomic resolution operation: identity lookup, requested/default-space selection and current membership authorization must observe a consistent view. Missing or ambiguous defaults, inactive membership and unauthorized selections fail closed. An implementation must not silently choose among multiple defaults.
8. PersonalSpaceScope remains a data-access scope, never authentication proof. Only trusted application-edge code may invoke the resolver with a principal created after successful authentication.
9. Every adapter, including in-process/local adapters, enforces the same owner and personal-space policy. In-process execution is not a security bypass.

## Alternatives considered

- **Hosted-only first:** rejected because it makes server identity and infrastructure assumptions foundational despite Kabayan's personal-agent use case.
- **Local-only first:** rejected because it delays validation of multi-owner isolation and hosted deployment requirements.
- **One database for every deployment:** rejected because an embedded local installation and a shared server have materially different operational needs.
- **OIDC/vendor types in the core:** rejected because provider-specific claims and token models do not belong in the domain API.
- **Caller-supplied owner/space IDs:** rejected because identifiers are selectors, not authorization evidence.
- **Separate repository reads for identity, default space and membership:** rejected because concurrent changes can make individually valid reads compose into an inconsistent authorization decision.

## Consequences

- The core exposes only small identity and scope-resolution contracts.
- The provider-neutral resolver and atomic repository port are implemented and unit-tested. A real authentication adapter and persistent repository implementation are still required.
- PostgreSQL schema, migrations, transaction semantics and isolation tests belong in the server persistence adapter, not in the core.
- Local-first persistence remains a planned adapter, not an implemented feature.
- Deployment-specific composition and configuration must be documented and tested independently.

## Security requirements

- The trusted edge must authenticate before constructing AuthenticatedPrincipal.
- Principal identity is the pair (issuer, subject); subject alone is not globally unique.
- Requested personal-space IDs must be checked against the authenticated principal on every resolution.
- Missing principal, unknown principal, missing or ambiguous default space and unauthorized requested space all fail closed.
- Repository implementations must prevent identity/default/membership reads from observing inconsistent snapshots; revocation must take effect on the next resolution according to the adapter's documented transaction semantics.
- Do not log raw credentials or bearer tokens. Avoid exposing whether another owner's space exists.
- Tests must include spoofed selectors, cross-owner access, issuer collisions and default-space resolution. Production adapter contract tests must additionally prove isolation under concurrent access and revocation.

## Compatibility and migration

The new repository operation is an internal core port change; no Andalus or ARIP contract changes are required. Future HTTP, local UI or service adapters must resolve scope at the edge and pass the resulting scope to domain services.