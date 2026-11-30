# ARIP implementation mapping — Andalus Runtime

Status: M0 implementation audit; evidence-based mapping, not a frozen public contract  
Inspected source: `andalus-ai/andalus` default branch (`main`) on 2026-11-26  
Scope: REST resources, operator REST/gRPC surfaces, selected SDK and memory classes. This is a source inspection, not a deployed-endpoint or end-to-end security test.

## 1. Executive conclusion

The current Runtime already exposes useful building blocks for a Kabayan integration:

- Agent execution and an SSE-formatted response endpoint through REST; the inspected stream path emits one final response event, not verified token/chunk streaming.
- Session and execution inspection/control through the operator REST API and gRPC `OperatorService`.
- Capability discovery through operator REST/gRPC.
- Run interaction snapshots and event-history retrieval through REST.
- Project/session CRUD and transcript streaming through separate gRPC services.
- Memory visualization and a memory export/import service inside the Runtime codebase.

However, the inspected APIs do **not** form one uniform client-facing agent API. In particular, agent invocation is not part of the inspected `OperatorService` protobuf; project sessions and operator sessions are distinct surfaces; interaction history is not a resumable event stream; and memory visualization/export is not a Kabayan-ready personal-memory CRUD API.

**Recommendation:** implement ARIP first as a small Kabayan-owned typed Java facade that maps to verified existing endpoints. Keep transport adapters separate. Do not add an Andalus module, protobuf service, or new wire protocol during this step.

## 2. Operation-to-implementation map

| ARIP logical operation | Existing implementation found | Assessment / mapping decision |
|---|---|---|
| `session.open` | `ProjectService.CreateSession` in `andalus_api.proto`; project/session CRUD | Project-scoped session creation exists. No create operation appears in the inspected operator session REST resource or `OperatorService`. Do not assume a project session is identical to an agent conversation/session. |
| `session.get` | `GET /api/operator/v1/sessions/{sessionId}`; `OperatorService.GetSession` | Existing operator-session inspection. Identity and resource scope must be enforced by the service layer. |
| `session.close` | `POST /api/operator/v1/sessions/{sessionId}/close`; `OperatorService.CloseSession`; project-session removal is separately exposed | Close and delete/remove are different semantics. Preserve that distinction. |
| `agent.invoke` | `POST /api/v1/agents/run` via `AgentResource.run` and `AgentClient.execute` | Existing REST execution entry point. It accepts prompt, strategy, skills, timeout, session/model identifiers and a context map. No corresponding invoke RPC was found in the inspected operator protobuf. |
| `agent.stream` | `POST /api/v1/agents/stream` using Server-Sent Events and `AgentClient.execute` | SSE framing exists, but the inspected `AgentClient.execute` contract returns one `Uni<AgentResponse>` and the response mapper emits one `data:` frame after completion (or one `error` frame). This is not verified token/chunk streaming; do not advertise it as live token streaming. |
| `run.submit` | Agent REST `/run`; agent REST `/stream` | The request starts execution through the agent client. The source does not establish that its returned run identifier is interchangeable with every execution/operator identifier. Verify correlation before unifying types. |
| `run.observe` | `GET /api/v1/agent-interactions/{runId}` and `GET /api/v1/agent-interactions/{runId}/events`; operator execution inspection | Snapshot and history retrieval exist. The `/events` handler returns a JSON history envelope, not a streaming/resumable event feed. |
| `run.cancel` | `POST /api/operator/v1/executions/{executionId}/cancel`; `OperatorService.CancelExecution` | Existing control operation. Verify how the execution ID relates to the agent run ID returned by `AgentClient.execute`. |
| Pause/resume/retry | Operator execution REST and `OperatorService` RPCs | Existing controls beyond the original ARIP minimum. Keep them as optional run-control capabilities. |
| `capability.discover` | `GET /api/operator/v1/capabilities`, `/type/{type}`, `/tag/{tag}`; matching `OperatorService.ListCapabilities*` RPCs | Discovery/listing exists. Results are operator capability summaries; this is not proof that a capability is authorized for a particular invocation. |
| `capability.invoke` | Agent execution accepts selected skills and invokes `AgentClient.execute` | No generic direct capability-invocation operation was found in the inspected operator REST/gRPC surface. Map only after determining whether the intended call is agent-mediated, tool-mediated or a separate runtime capability API. |
| `context.resolve` | Agent request accepts a `context` map; SDK contains `AndalusContextComposer` | No dedicated context-resolution REST/gRPC operation was identified in the inspected API files. Do not invent one. Treat context composition as client-side or agent-request context until a specific runtime API is verified. |
| `approval.request/respond` | Framework execution interaction contracts include approval request/decision/store abstractions | No dedicated approval REST/gRPC endpoint was identified in the inspected API files. Determine whether approvals are delivered through the runtime interaction/event mechanism or require an existing UI/client integration before defining a remote mapping. |
| `memory.query/mutate` | Memory visualization REST/gRPC projections; Runtime memory providers and export/import service | Visualization is projection-oriented, not a general query/mutation API. Export/import exists in Runtime code, but the inspected service is not a complete personal-data lifecycle API. Kabayan should retain its own personal-memory semantics and must not treat these endpoints as ready for personal memory CRUD. |

## 3. Concrete API surfaces inspected

### 3.1 Agent execution — REST

Source: `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/AgentResource.java`

- Base path: `/api/v1/agents`
- `POST /run`: invokes `AgentClient.execute(...)` and maps the result to a JSON response.
- `POST /stream`: invokes the same client with the request's stream flag enabled and emits an SSE-formatted response.
- `GET /skills` and `GET /skills/{skillId}`: skill catalog.
- `GET /health`: skill health summary.

The request includes `prompt`, `systemPrompt`, `strategy`, `skills`, `maxSteps`, `timeout`, `sessionId`, `modelId` and `context`. The response mapper exposes `runId` and `requestId` alongside the answer and execution summary.

The resource's `trustedRequest` derives authenticated user identity from Quarkus `SecurityIdentity`, derives tenant from the trusted identity attribute, and removes identity-shaped keys (`tenantId`, `userId`, roles, permissions and principal fields) from the caller-supplied context map. An authenticated request without a trusted tenant is rejected. However, the inspected request mapper substitutes the literal tenant `default` when the trusted request has no tenant, and `trustedRequest` does not itself reject anonymous callers. Kabayan must require authenticated identity and a real tenant before invoking this endpoint; do not rely on the Runtime's anonymous fallback for personal data.

### 3.2 Session and execution controls — REST and gRPC

REST resources:

- `/api/operator/v1/sessions`: list, inspect, suspend, resume and close.
- `/api/operator/v1/executions`: list, inspect, pause, resume, cancel and retry.
- `/api/operator/v1/capabilities`: list, inspect, filter by type and filter by tag.

gRPC: `api/andalus-api-grpc/src/main/proto/andalus/operator/v1/operator.proto` defines `OperatorService` with corresponding session, execution and capability RPCs.

The protobuf `OperatorRequestContext` carries correlation ID, request ID and string attributes. The gRPC context resolver derives principal and tenant from the authenticated `SecurityIdentity`, strips caller-provided identity-shaped attributes and populates roles/permissions from trusted identity attributes. The REST resolver follows the same general pattern.

These are operator APIs. The service implementations provide the actual guard: `DefaultExecutionOperatorService` and `DefaultSessionOperatorService` call explicit permission checks and require the target resource's tenant to equal the trusted context tenant. Their convenience constructors default to `DenyAllOperatorAuthorization`. The standard policy checks explicit permission grants and requires a tenant for tenant-scoped operations. Important limitation: the inspected ownership predicates compare tenant IDs, not user IDs; tenant authorization is not equivalent to per-user isolation. The context resolvers also permit an anonymous context with empty roles/permissions, which should be denied by the configured policy. The existence of a resolver is not proof that every deployment has authentication enabled or that every operation has the required policy configuration. Kabayan must test tenant and user isolation end to end.

### 3.3 Run interaction and lifecycle

Sources:

- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/execution/AgentInteractionRestResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/execution/ExecutionResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/execution/CheckpointResource.java`

The interaction resource exposes a run snapshot and an event-history list. The execution resource exposes state, transitions, transition history and recovery assessment/plan/execute. Checkpoint endpoints provide checkpoint persistence/inspection operations. Unlike the operator resource, the inspected `ExecutionResource` methods call the state machine/recovery coordinator directly and do not resolve `SecurityIdentity`, an `OperatorContext` or an authorization service. Its unit tests exercise these methods without an identity context. No deployment-wide filter guarantee was established by this audit. Treat these general lifecycle/recovery endpoints as unsafe for remote Kabayan control until a server-side authz/resource-ownership boundary is verified.

Do not describe `GET .../events` as a resumable stream: it returns a JSON response containing the current history. Do not promise replay cursors, retention guarantees, idempotency or cross-reconnect stream resumption until the implementation proves them.

There are several identifiers in play (`sessionId`, `runId`, `executionId`, `attemptId`, `checkpointId`). Keep them as distinct value types in Kabayan until source-level correlation and lifecycle ownership are verified.

### 3.4 gRPC boundaries

Inspected protobufs:

- `api/andalus-api-grpc/src/main/proto/andalus/operator/v1/operator.proto`
- `api/andalus-api-grpc/src/main/proto/andalus_api.proto`

The operator protobuf covers capability discovery and session/execution controls. The general API protobuf covers project/session CRUD, code generation streaming, transcript append/read streaming, SDK/model operations, knowledge services and memory visualization services.

Important distinction: `SdkService.SdkStream` streams provider/model output for an SDK session. It is not evidence of a general-purpose `agent.invoke/agent.stream` RPC. Likewise, project-session CRUD is not interchangeable with operator session lifecycle.

### 3.5 Memory surfaces and limitations

Inspected sources:

- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/MemoryVisualizationResource.java`
- `api/andalus-api-grpc/src/main/proto/andalus_api.proto` (`MemoryVisualizationService`)
- `modules/andalus-hermes/src/main/java/tech/kayys/andalus/memory/MemoryExportService.java`
- `modules/andalus-hermes/src/main/java/tech/kayys/andalus/hermes/MemoryPortabilityResource.java`

Memory visualization exposes overview, graph, vectors, working state, procedural view, timeline and full-view projections. It is not a record-level personal memory CRUD API.

The inspected REST visualization resource accepts user/tenant/workspace identifiers as query parameters and sets wildcard CORS headers. This audit did not establish the authorization behavior of every underlying projection/store. **Do not expose this surface as Kabayan's personal-memory API until server-side tenant/owner enforcement and deployment CORS policy are verified.**

The REST portability resource exposes export, import, backup and backup-list endpoints, but no deletion endpoint was found in this resource. It accepts user/tenant identifiers as query parameters for export/backup and does not itself resolve them from an authenticated principal. Import validates the snapshot agent ID against the path but does not visibly bind the snapshot to an authenticated owner/tenant in this resource. The backup endpoint accepts a caller-supplied filesystem path. Deployment-wide authentication/authorization filters may exist elsewhere, but they were not verified in this source audit; do not infer that these parameters are trusted or that the custom path is safe.

The export service aggregates records from registered providers and includes agent/user/tenant identifiers in snapshot metadata. In the inspected implementation, provider export is invoked by agent ID and provider exceptions are swallowed. That is insufficient evidence for a complete, user-scoped export/delete contract. Kabayan must not promise complete export or deletion based solely on this service.

## 4. Recommended Kabayan adapter boundary

Implement a Kabayan-owned typed facade with transport-specific adapters behind it:

```mermaid
flowchart LR
  K[Kabayan application services] --> F[Typed Andalus client facade]
  F --> R[REST adapter]
  F --> G[gRPC operator adapter]
  R --> A[Agent run and SSE APIs]
  R --> O[Operator REST APIs]
  G --> O2[OperatorService]
  G --> P[Project / transcript / SDK services]
  A --> AR[Andalus Runtime]
  O --> AR
  O2 --> AR
  P --> AR
```

The facade should initially expose only operations whose semantics are verified:

- invoke an agent and receive a typed result;
- invoke/consume the existing SSE stream with explicit terminal/error handling;
- list/inspect capabilities;
- inspect and control sessions/executions where the caller is authorized;
- retrieve run interaction snapshots/history as snapshots, not as a resumable stream.

Keep the transport choice out of Kabayan domain services. A same-JVM adapter can be added later only if a stable service boundary exists and it preserves the same security and audit behavior.

Do not yet expose generic `capability.invoke`, resumable `run.observe`, remote approval methods, context resolution or personal memory CRUD as implemented facade methods.

## 5. M0 findings and follow-up decisions

| Finding | Consequence | Required follow-up |
|---|---|---|
| Agent invoke/stream currently found in REST, not in inspected OperatorService gRPC | Remote typed client cannot assume a matching agent gRPC RPC | Decide whether REST/SSE is sufficient for M1 or whether a genuinely reusable gRPC gap exists |
| Operator sessions and project sessions are separate APIs | A single Kabayan `SessionId` abstraction may conflate distinct lifecycles | Define Kabayan conversation/session ownership and maintain explicit external ID mappings |
| Agent run, execution and attempt identifiers are distinct in source | Cancel/observe may target a different identifier than the agent invocation result | Trace ID creation/propagation through AgentClient and backend execution before binding them |
| Interaction history endpoint returns a JSON snapshot | No verified resume cursor, replay contract or backpressure behavior | Define polling/snapshot semantics for M1; defer resumable event streaming |
| Capability discovery is present, generic direct capability invocation is not established | Discovery cannot be treated as authorization or invocation | Trace agent/tool dispatch path and policy enforcement |
| Approval SPI exists but remote endpoint mapping is unverified | ARIP approval operations remain conceptual | Inspect interaction bus, approval store and UI/event integration before designing a client operation |
| Memory visualization is not CRUD and has caller-supplied scope parameters | Unsafe to treat as personal-memory API without more evidence | Audit projection/store authorization and CORS; define Kabayan memory lifecycle independently |
| Memory export service swallows provider failures and calls export by agent ID | Cannot claim complete, tenant-safe export/delete | Audit provider scope semantics; add completeness and deletion guarantees only in the owning implementation |

## 6. M1 implementation sequence

1. Trace the response types and ID propagation from `AgentResource` → `AgentClient` → execution backend.
2. Trace operator service authorization for session/execution/capability operations, including tenant/resource scope.
3. Define Kabayan's own conversation/session identity and explicit mappings to Andalus project-session and operator-session IDs.
4. Implement a narrow REST client for agent run and SSE, plus a gRPC/REST operator client only for verified controls.
5. Add contract tests for identity spoofing, anonymous rejection, tenant mismatch, same-tenant cross-user isolation, unauthorized resource access, cancellation and stream termination. Do not bind the unguarded general execution lifecycle endpoints.
6. Defer new gRPC/protobuf contracts until the REST/SSE and operator APIs are proven insufficient for a reusable first-party client.

## 7. Source inventory

- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/AgentResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/execution/AgentInteractionRestResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/execution/ExecutionResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/execution/CheckpointResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/operator/rest/session/SessionOperatorResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/operator/rest/execution/ExecutionOperatorResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/operator/rest/capability/CapabilityOperatorResource.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/operator/rest/OperatorRestContextResolver.java`
- `api/andalus-api-grpc/src/main/java/tech/kayys/andalus/api/grpc/operator/OperatorGrpcService.java`
- `api/andalus-api-grpc/src/main/java/tech/kayys/andalus/api/grpc/operator/OperatorGrpcContextResolver.java`
- `api/andalus-api-grpc/src/main/proto/andalus/operator/v1/operator.proto`
- `api/andalus-api-grpc/src/main/proto/andalus_api.proto`
- `modules/andalus-hermes/src/main/java/tech/kayys/andalus/memory/MemoryExportService.java`


## 8. M1 source-trace audit — invocation, IDs, authorization and streaming

Inspected additional Runtime source on 2026-11-26:

- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/AgentRunRequestMapper.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/api/rest/AgentRunResponseMapper.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/agent/core/core/AgentClient.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/agent/core/core/RuntimeAgentClient.java`
- `runtime/andalus-sandbox/src/main/java/tech/kayys/andalus/operator/runtime/execution/DefaultExecutionOperatorService.java`
- `runtime/andalus-sandbox/src/main/java/tech/kayys/andalus/operator/runtime/session/DefaultSessionOperatorService.java`
- `runtime/andalus-sandbox/src/main/java/tech/kayys/andalus/operator/authorization/DefaultOperatorAuthorizationPolicy.java`
- `runtime/andalus-sandbox/src/main/java/tech/kayys/andalus/operator/runtime/DenyAllOperatorAuthorization.java`
- `api/andalus-api-rest/src/test/java/tech/kayys/andalus/api/rest/execution/ExecutionResourceTest.java`
- `modules/andalus-hermes/src/test/java/tech/kayys/andalus/agent/api/AgentRunResponseMapperTest.java`
- `runtime/andalus-sandbox/src/test/java/tech/kayys/andalus/operator/OperatorAuthorizationDefaultTest.java`

### 8.1 Invocation and response identifiers

The REST flow is verified only to this extent:

1. `AgentResource.run` calls `AgentRunRequestMapper.toAgentRequest(..., false)`.
2. `AgentRunRequestMapper` builds the agent request, including the supplied `sessionId`, selected strategy, model, context, timeout and stream flag.
3. `AgentResource` calls `AgentClient.execute(AgentRequest, AgentCallerContext, agentId)`; the concrete `RuntimeAgentClient` overrides this trusted-caller overload.
4. The exposed `AgentClient` interface returns `Uni<AgentResponse>`.
5. `AgentRunResponseMapper` serializes `response.runId()` and `response.requestId()` in the HTTP response.

The follow-up source trace resolves the mapping: `RuntimeAgentClient.execute(request, caller, agentId)` calls `AgentExecutionService.create(...)`, invokes `execution.execute()`, then calls `toTransportResponse(request, execution.id(), response)`. `toTransportResponse` assigns that value to `AgentResponse.runId`; `AgentExecutionService.create` creates an `ExecutionIdentity` and supplies `identity.executionId()` as the `DefaultAgentExecution` ID. Therefore, for this production implementation, `runId` is exactly the Runtime execution ID used by the operator execution service. The `RuntimeAgentClientTest` asserts the response run ID equals the fake execution's ID (`execution-123`). Kabayan may use a validated `RunId` → `ExecutionId` adapter for this implementation, but should retain distinct types in its own domain so a different `AgentClient` implementation cannot silently change the contract.

The invocation request's `sessionId` is passed into `AgentRequest`; this is not proof that it refers to the same object managed by the operator session service or the gRPC project-session service. Keep the three concepts distinct until an implementation-level mapping is found.

### 8.2 Streaming is SSE framing, not verified token streaming

The inspected stream endpoint calls `AgentClient.execute(...)`, whose declared return type is `Uni<AgentResponse>`, then transforms that single response through `AgentRunResponseMapper.streamData`. The mapper formats one `data: ...\\n\\n` frame containing the completed response answer. A failure is mapped to one `event: error` frame. The concrete `RuntimeAgentClient` attaches Mutiny `onCancellation().invoke(execution::cancel)` to the completion `Uni`; `DefaultAgentExecution.cancel()` transitions the execution state to `CANCELLED` and signals its cooperative cancellation token. This verifies cancellation propagation at the client/subscription boundary in source, but the inspected tests do not prove that a real HTTP client disconnect cancels the JAX-RS SSE subscription all the way through to the execution.

The mapper tests assert these exact single-frame strings. The inspected API therefore verifies an SSE-formatted response, but not incremental token/chunk delivery, event IDs, replay, heartbeat, resumability or a multi-event terminal protocol. The JAX-RS HTTP-disconnect-to-subscription-cancellation path remains unverified. Kabayan should expose this initially as an asynchronous request with an SSE-wrapped final response, not promise a live streaming transcript. A true streaming contract needs a separate source trace and conformance test.

### 8.3 Operator authorization and resource ownership

The inspected operator service implementations enforce two layers:

- `DefaultOperatorAuthorizationPolicy` validates that a permission is registered, that the requested scope matches the permission scope, that the subject has the explicit permission, and (for tenant scope) that a tenant is present. Platform scope also requires a platform-operator role.
- `DefaultExecutionOperatorService` and `DefaultSessionOperatorService` authorize each operation and then check that the target execution/session exists in the same tenant as the caller's context. Control operations repeat the resource lookup and tenant check before mutating it.
- The default service constructors use `DenyAllOperatorAuthorization`, which denies all operations unless a configured authorization implementation is supplied.

The resource ownership check is **tenant-only**: it does not compare `OperatorContext.userId()` with `ExecutionInfo.userId()` or `SessionInfo.userId()`. Kabayan must not assume that a tenant-scoped operator permission provides per-user privacy. For a personal agent, require a dedicated principal/owner check at the Kabayan boundary and verify whether the Runtime needs a narrowly scoped user-level authorization extension before exposing shared-tenant controls.

### 8.4 Two distinct execution control surfaces

Do not conflate these APIs:

- `/api/operator/v1/executions/{executionId}/...` delegates to `ExecutionOperatorService`, which performs explicit permission and tenant checks.
- `/api/v1/executions/{executionId}/...` delegates directly to `ExecutionStateMachine` and `ExecutionRecoveryCoordinator`. The inspected resource has no principal/context/authorization dependency. Its unit tests call the methods directly with no identity context. This source audit did not establish a deployment-wide auth filter that closes the gap.

Kabayan should use only the operator execution surface for controls, and only after policy and resource ownership are verified. Do not call the general execution state-transition or recovery endpoints from a remote personal-agent client.

### 8.5 Agent invocation identity policy

The `AgentResource.trustedCall` method creates a trusted `AgentCallerContext` from `SecurityIdentity`, strips caller-supplied identity-shaped context keys, and rejects an authenticated identity without a trusted tenant. It does not itself reject anonymous callers. `AgentRunRequestMapper` fills a missing request tenant with the literal `default`, but the concrete `RuntimeAgentClient.toRuntimeRequest` deliberately takes tenant and user from the trusted caller context rather than the mapped request fields. Thus the mapper fallback is not propagated as authenticated ownership by this implementation. The actual invocation path still depends on a configured `AgentDefinitionResolver`, whose contract requires tenant-scoped lookup and invocation authorization; the inspected Runtime tree contains the interface and tests but no production resolver implementation. The test suite verifies resolver absence fails closed and an empty resolver result is surfaced as not-found, but does not verify the production resolver's anonymous/tenant behavior.

Kabayan must require authenticated owner and tenant context itself and must not rely on an unverified deployment resolver.

### 8.6 M1 contract decisions

| Concern | Verified result | Kabayan decision |
|---|---|---|
| Agent result identity | `RuntimeAgentClient` maps `execution.id()` directly to `AgentResponse.runId` | Map validated `RunId` to Runtime `ExecutionId` in the adapter; retain distinct Kabayan types |
| Session identity | Request forwards `sessionId`; project/operator lifecycle remains separate | Own conversation ID in Kabayan and store explicit external mappings |
| SSE/cancellation | One final answer frame or one error frame; `Uni` cancellation invokes `execution.cancel()` in `RuntimeAgentClient` | Treat as final-result SSE; test actual HTTP disconnect propagation before promising reliable remote cancellation |
| Operator authorization | Explicit permission plus tenant match; default deny | Use operator APIs only, fail closed, add owner-level isolation for Kabayan |
| Same-tenant users | Service predicates do not compare user IDs | Treat as unresolved privacy boundary; require owner checks before personal-agent controls |
| General execution resource | No resource-level identity/authorization visible in inspected source | Do not expose these endpoints remotely |
| Anonymous agent request | REST builds an anonymous caller context; runtime request tenant comes from caller, not mapper fallback; concrete resolver is not present in the audited source tree | Kabayan rejects anonymous invocation; verify the configured resolver and authentication in the deployment |

### 8.7 Remaining M1 work

1. Verify that the deployable application binds `RuntimeAgentClient` and supplies a production `AgentDefinitionResolver`; the inspected repository contains the resolver contract and tests but no concrete implementation.
2. Verify that the deployed authentication configuration always supplies a trusted principal and tenant for personal-agent invocations.
3. Verify same-tenant per-user isolation for operator session/execution controls; the audited service ownership predicates are tenant-scoped.
4. Add an HTTP-level test that disconnecting the SSE client cancels the subscription and invokes `AgentExecution.cancel()`; source-level Mutiny cancellation propagation alone does not prove JAX-RS disconnect behavior.
5. Add integration tests for anonymous rejection, forged identity rejection, cross-tenant denial, same-tenant cross-user denial, and cancellation using the exact `runId`/execution ID.
6. Once deployment resolver/authentication and owner-level controls are verified, implement Kabayan's typed client adapter. No Andalus source changes are proposed in this M1 documentation step.


## 9. Follow-up source trace — execution ID and cancellation

Inspected additional Runtime source and tests on 2026-11-30:

- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/agent/core/core/RuntimeAgentClient.java`
- `api/andalus-api-rest/src/main/java/tech/kayys/andalus/agent/core/core/AgentDefinitionResolver.java`
- `api/andalus-api-rest/src/test/java/tech/kayys/andalus/agent/core/core/RuntimeAgentClientTest.java`
- `modules/andalus-hermes/src/test/java/tech/kayys/andalus/agent/api/AgentResourceTest.java`
- `runtime/andalus-runtime-core/src/main/java/tech/kayys/andalus/execution/AgentExecutionService.java`
- `runtime/andalus-runtime-core/src/main/java/tech/kayys/andalus/execution/ExecutionIdentity.java`
- `runtime/andalus-runtime-core/src/main/java/tech/kayys/andalus/execution/DefaultAgentExecution.java`
- `runtime/andalus-runtime-core/src/test/java/tech/kayys/andalus/execution/AgentExecutionServiceToolContextTest.java`

### 9.1 Authoritative run ID mapping

The concrete flow is now verified:

1. `AgentResource` calls the three-argument `AgentClient.execute(request, caller, agentId)` overload.
2. The CDI `RuntimeAgentClient` requires a non-null request, trusted caller and explicit agent ID.
3. It resolves the logical agent through `AgentDefinitionResolver.resolve(agentId, request, caller)`. Missing resolver configuration fails; an empty result or mismatched resolved ID is returned as not-found.
4. It converts the request using `caller.tenantId()` and `caller.userId()`, not caller-supplied request identity fields.
5. `AgentExecutionService.create(..., caller)` creates an `ExecutionIdentity`; its `executionId` is passed into `DefaultAgentExecution` as `id`.
6. `RuntimeAgentClient` calls `execution.execute()`, then maps `execution.id()` to transport `AgentResponse.runId`.

The unit test `RuntimeAgentClientTest.resolvesAgentForCallerAndPassesTrustedContextIntoExecutionService` asserts that the returned `runId` is the ID returned by the created execution. Therefore the concrete Runtime implementation has a direct `runId == executionId` mapping. This is stronger than merely correlating separate IDs by convention.

**Kabayan decision:** expose a validated mapping helper from the Runtime client adapter to the operator execution ID, while retaining separate domain types (`RunId` and `ExecutionId`) to make the transport-specific equivalence explicit and replaceable. Do not assume all future `AgentClient` implementations use this mapping.

### 9.2 Cancellation propagation

The concrete client attaches `onCancellation().invoke(execution::cancel)` to the `Uni` created from the execution completion stage. `DefaultAgentExecution.cancel()` transitions the state to `CANCELLED` (unless already terminal), signals its cooperative cancellation token, and reconciles transition races against the authoritative state store.

This establishes the in-process propagation chain:

```text
Mutiny subscription cancellation
  -> RuntimeAgentClient Uni cancellation callback
  -> AgentExecution.cancel()
  -> DefaultAgentExecution cancellation state transition
  -> cooperative CancellationToken signal
```

The source trace does **not** establish that a remote HTTP disconnect reliably cancels the JAX-RS SSE subscription. The resource returns a `Multi` derived from a `Uni`; a transport-level integration test is still needed to prove disconnect-to-execution cancellation. Also, the operator cancellation API remains a separate control path and must be used only with its permission/ownership checks.

### 9.3 Trusted identity and agent resolution

The request mapper's `default` tenant fallback is not the authoritative runtime identity for the inspected concrete implementation: `RuntimeAgentClient.toRuntimeRequest` uses the trusted `AgentCallerContext` tenant/user. The REST resource can still construct an anonymous caller context, so the deployment's resolver is a critical authorization boundary.

The `AgentDefinitionResolver` interface explicitly requires tenant-scoped lookup and agent-level invocation authorization. Its unit tests verify missing resolver configuration fails closed and a resolver returning empty is treated as not-found. The audited repository tree did not contain a concrete production resolver implementation, so its actual behavior and deployment binding remain unverified.

### 9.4 Revised M1 status

| Item | Status |
|---|---|
| Run ID to execution ID mapping | **Source-verified** for `RuntimeAgentClient` |
| In-process cancellation propagation | **Source-verified** from Mutiny cancellation to `AgentExecution.cancel()` |
| HTTP disconnect cancellation | **Not verified**; needs JAX-RS integration test |
| Production agent resolver | **Not found in audited repository tree**; deployment binding required |
| Trusted authentication/tenant configuration | **Not verified at deployment level** |
| Operator per-user ownership | **Not verified**; audited ownership checks are tenant-only |

This narrows the remaining work: Kabayan can now design its run/execution identifier mapping against the concrete Runtime client, but should not ship remote cancellation or agent invocation as production-ready until the HTTP disconnect behavior, deployment resolver and owner-level authorization are verified.


## 10. Kabayan M1 identifier implementation

The Kabayan core now contains:

- `tech.kayys.kabayan.agent.AgentRunId`: opaque provider-returned run identifier.
- `tech.kayys.kabayan.agent.RuntimeRunReference`: an explicit mapping to a namespaced `RuntimeResourceRef` of kind `EXECUTION`.

`RuntimeRunReference.fromAndalusRuntime(...)` is intentionally provider-specific and documents the audited `RuntimeAgentClient` guarantee that `AgentResponse.runId == execution.id()`. The constructor rejects a non-execution resource kind or a mismatched opaque identifier. Focused tests cover successful mapping, mismatched IDs, wrong resource kind and blank IDs.

This increment does not implement HTTP invocation, authentication, a production resolver, remote cancellation, or persistence. The typed reference is the contract seam that a future Kabayan-owned Runtime client can use without conflating run IDs with other resource namespaces.
