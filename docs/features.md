# Module Features

This module provides the following features:

| Feature | Description |
|---------|-------------|
| [API Gateway Route Management](features/api-gateway-route-management.md) | API Gateway services and routes are automatically created, updated, and deleted as modules are entitled, upgraded, and revoked, keeping gateway state consistent with entitlement state. |
| [Entitlement Execution Timeout](features/entitlement-execution-timeout.md) | Synchronous entitlement operations that exceed the configured execution timeout end in a terminal `failed` state and return `400` with a flow identifier, instead of hanging indefinitely. |
| [Async Stage Result Tracking](features/async-stage-result-tracking.md) | Event-publishing stages can remain `IN_PROGRESS` after sending a Kafka event and advance to a terminal status only when the downstream service reports back via the `resource-result` topic. |
| [Async Tenant Job Completion](features/async-tenant-job-completion.md) | When a module answers its tenant call with a tenant job, the entitlement waits until the job completes; a failed or timed-out job fails the module stage with an error naming the module, and no entitlement is stored for it. |
| [Platform Application Entitlement](features/platform-application-entitlement.md) | Platform-scoped applications are entitled and upgraded once for the whole deployment through a synchronous, all-or-nothing endpoint, with dependency checks against other platform applications and against every tenant. |
| [Platform Operation Lock](features/platform-entitlement-lock.md) | While a platform operation runs, tenant-scoped operations and other platform operations fail fast with `409 Conflict` and a `Retry-After` header instead of waiting. |
| [Entitled Applications Lookup](features/entitled-applications-lookup.md) | Returns a page of application descriptors entitled to a tenant by name; tenant and application descriptor lookups are cached, while the entitled application list is always read fresh. |
| [Optional Dependency Ordering](features/optional-dependency-ordering.md) | A module's `optional` interfaces order installation so that a compatible provider changed by the same operation runs before its consumer, within an application and across applications of one request; off by default, with a shadow mode that logs the difference. |
