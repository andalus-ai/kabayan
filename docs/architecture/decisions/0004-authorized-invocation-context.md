# ADR 0004 — Composed authorized invocation context

- **Status:** Accepted
- **Date:** 2026-12-01
- **Owners:** Kabayan

## Context

M1 now has separate ports for resolving an authenticated principal to a Kabayan personal-space scope and mapping that authorized scope to explicit Andalus Runtime tenant/user identifiers. Calling these ports independently from every transport adapter risks inconsistent ordering, omitted authorization or accidental Runtime identity resolution before owner scope is established.

## Decision

Add one application-level composition service, `AuthorizedInvocationContextResolver`, with the strict order:

1. Accept an `AuthenticatedPrincipal` already produced by trusted credential verification.
2. Resolve and authorize the requested/default Kabayan personal-space scope.
3. Only after successful scope resolution, map to explicit Runtime tenant/user identifiers.
4. Return an immutable `AuthorizedInvocationContext` that validates principal/scope consistency.

A missing scope result is denied. A failed scope authorization prevents Runtime identity mapping from being called. The context and its string representation must not expose identity values.

This service does not authenticate credentials, prove that a caller-created principal is genuine, or implement persistence. Only the trusted edge adapter may pass principals to it. Runtime transport adapters must consume the resulting context rather than accept identity fields from request payloads.

## Alternatives considered

- **Let each REST/gRPC adapter call both resolvers:** rejected; ordering and policy would be duplicated.
- **Resolve Runtime identity before personal-space authorization:** rejected; may disclose or map unauthorized scope.
- **Treat principal construction as authentication:** rejected; Java value construction is not credential verification.
- **Put authentication framework dependencies in core:** rejected; core remains framework/provider-neutral.

## Consequences

- One testable application boundary enforces scope-before-Runtime mapping.
- Unit tests can prove denied scopes never trigger Runtime mapping.
- Production adapters still need authentication, persistent access repository and Runtime mapping implementations.
- This composition alone is not an invocation client and does not prove deployment authorization.

## Sequence

```mermaid
sequenceDiagram
  autonumber
  participant Edge as Trusted authentication edge
  participant Resolver as Invocation context resolver
  participant Scope as Personal-space scope resolver
  participant Store as Access repository
  participant RuntimeMap as Runtime identity mapping
  participant Client as Runtime client
  Edge->>Edge: Verify credentials and issuer/audience/expiry
  Edge->>Resolver: AuthenticatedPrincipal + requested space
  Resolver->>Scope: Resolve principal and requested space
  Scope->>Store: Resolve owner and check membership
  Store-->>Scope: Authorized owner/space
  Scope-->>Resolver: PersonalSpaceScope
  Resolver->>RuntimeMap: Resolve explicit tenant/user mapping
  RuntimeMap-->>Resolver: RuntimeInvocationIdentity
  Resolver-->>Edge: AuthorizedInvocationContext
  Edge->>Client: Invoke using trusted context
```

## Compatibility

Additive Kabayan-only API. No Andalus or Andalus Framework changes. No wire format, transport, persistence schema or credential representation is introduced.
