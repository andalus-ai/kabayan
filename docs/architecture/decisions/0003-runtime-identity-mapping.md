# ADR 0003 — Explicit Runtime identity mapping

- **Status:** Accepted
- **Date:** 2026-12-01
- **Owners:** Kabayan

## Context

Kabayan has its own authenticated-principal and personal-space identity model. Andalus Runtime invocation requires a trusted Runtime tenant and user context. These identifier domains have different issuers, lifecycles and authorization semantics. Equating a Kabayan owner ID, personal-space ID, identity-provider subject or issuer with a Runtime tenant/user ID would create an implicit trust boundary and could leak or mis-scope personal data.

The audited Runtime invocation path uses trusted caller context for tenant and user identity. A request's identity-shaped fields are not authoritative. The Runtime deployment's production agent resolver and authentication configuration remain unverified.

## Decision

1. Keep the Kabayan core transport- and identity-provider-neutral.
2. Represent Runtime tenant and user identifiers as distinct opaque value types.
3. Add a `RuntimeIdentityResolver` port that accepts an authenticated principal and an already-authorized `PersonalSpaceScope`, and returns a `RuntimeInvocationIdentity`.
4. Treat the resolver as a trusted adapter. It must verify that the principal is authorized for the supplied scope and obtain Runtime IDs from an explicit authoritative mapping.
5. Never derive Runtime IDs from owner, personal-space, issuer or subject strings by convention.
6. Missing, ambiguous, stale or unauthorized mappings fail closed. No default tenant, anonymous invocation or caller-provided Runtime identity is allowed.
7. Keep bearer credentials outside domain identity objects. Credential acquisition/forwarding belongs to the future transport/authentication adapter.
8. Redact identity and scope values from accidental object stringification.

## Alternatives considered

- **Reuse owner ID as Runtime user ID:** rejected; different identity authorities and lifecycle.
- **Reuse personal-space ID as Runtime tenant ID:** rejected; data scope is not proof of Runtime tenant membership.
- **Use identity-provider subject directly:** rejected; subject is issuer-scoped and may not correspond to Runtime provisioning.
- **Accept tenant/user from request context:** rejected; caller-controlled and spoofable.
- **Hard-code a default tenant:** rejected; breaks isolation and masks missing provisioning.
- **Put Runtime-specific IDs in the Kabayan principal:** rejected; couples authentication to one execution provider.

## Consequences

- The domain core can validate and carry an explicit identity mapping without depending on Quarkus, OIDC or a Runtime transport.
- Local-first deployments may use a local trusted mapping adapter; hosted deployments may use a durable owner-to-Runtime mapping store.
- A mapping contract alone does not authenticate a caller or prove authorization. Trusted adapter implementation and end-to-end negative tests are mandatory.
- Runtime client implementation remains blocked on verified deployment authentication, agent resolver binding and same-tenant per-user authorization.
- Runtime credentials and operator-control permissions remain separate concerns and must not be inferred from the identity mapping.

## Compatibility and migration

The types and port are additive. No Andalus or Andalus Framework changes are required. Existing session/run/execution identifiers remain distinct. A future transport adapter must consume `RuntimeInvocationIdentity` and bind its values only to the trusted Runtime caller context; it must not serialize them into untrusted prompt/context fields.
