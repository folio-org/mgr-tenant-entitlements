---
feature_id: platform-application-entitlement
title: Platform Application Entitlement
updated: 2026-12-07
---

# Platform Application Entitlement

## What it does
Platform-scoped applications are entitled, upgraded, and revoked once for the whole deployment, not per tenant. `POST`
entitles a set of platform applications, `PUT` replaces their entitled versions with higher ones, and `DELETE` revokes
them. All calls are synchronous: when they return, the entitlement record is updated and the flow has reached a
terminal state. No modules are installed for platform applications; only their entitlement and dependency records are
stored.

## Why it exists
Some applications belong to the platform rather than to a tenant. They need a single deployment-wide entitlement whose
version is checked against the applications that depend on it in every tenant, instead of being entitled tenant by
tenant.

## Entry point(s)
| Method | Path | Description |
|--------|------|-------------|
| POST | /entitlements/platform | Entitles platform-scoped applications. Returns `201` with the entitlements and the `flowId` |
| PUT | /entitlements/platform | Replaces entitled versions of platform-scoped applications with higher versions. Returns `200` with the entitlements and the `flowId` |
| DELETE | /entitlements/platform | Revokes entitled versions of platform-scoped applications. Returns `200` with the revoked application ids and the `flowId` |

The request body is `{ "applications": [ "<name>-<version>", ... ] }` with 1 to 50 application ids and no tenant. The
`x-okapi-token` header is accepted. The permissions are `mgr-tenant-entitlements.entitlements.platform.item.post`,
`mgr-tenant-entitlements.entitlements.platform.item.put`, and
`mgr-tenant-entitlements.entitlements.platform.item.delete`.

## Business rules and constraints
- The request is atomic: if any application is invalid, the whole request is rejected and nothing is entitled,
  changed, or revoked.
- The same application name may appear only once in a request.
- Every application must be platform-scoped.
- Only one version of an application is entitled at a time.
  - Entitle is rejected while a different version of the same application is entitled. Repeating the same entitle
    request succeeds.
  - Upgrade requires an entitled version and a higher requested version. Repeating the same upgrade succeeds.
  - Revoke is rejected if a different version is entitled than the one requested. If no version is entitled because
    an earlier attempt completed, the application is treated as already revoked and does not fail the request.
- Required dependencies of an application must already be entitled with a version in the declared range. Applications
  in the same request are processed in dependency order. Optional dependencies are not required to be entitled.
- Upgrade checks every dependent application before any change is applied. A new version is rejected if it falls
  outside the declared range of a required dependency of
  - another entitled platform application, or
  - an application entitled for any tenant.

  Optional dependencies are ignored in this check. A platform application that is upgraded in the same request is
  not checked against its previously stored dependencies; its new version is checked as part of the request.
- Revoke checks every dependent application before any change is applied. Revocation is rejected if the version being
  revoked still satisfies the declared range of a required dependency of
  - another entitled platform application not included in the same revoke request, or
  - an application entitled for any tenant.

  Optional dependencies are ignored in this check. A platform application included in the same revoke request is not
  treated as a blocker; removing it alongside its dependency is valid.
- Dependencies declared by an application are stored whether or not the parent is entitled. This includes optional
  ones.
- Platform-scoped applications cannot be entitled per tenant. The tenant endpoints reject a request that
  names a platform-scoped application directly:
  - entitle (`POST /entitlements`) and desired state (`PUT /entitlements/state`): the check runs on the requested
    applications before any dependency is resolved, so nothing is stored for the tenant.
  - upgrade (`PUT /entitlements`): the check runs after the tenant's entitled version of the application is found,
    so it applies to an application that was entitled while it was tenant-scoped and whose new version is platform-scoped.
    A platform-scoped application the tenant has no entitlement for fails earlier with
    `Invalid applications provided for upgrade`. The tenant keeps its entitled version.

  Revoke (`DELETE /entitlements`) has no such check. A platform-scoped application that is only a dependency of a
  requested tenant application is not rejected.

## Error behavior
- `400` with the validation message, and the flow identifier in the `x-mgr-tenant-entitlement-flow-id` response
  header. The flow ends in `cancelled`. Messages:
  - `Request contains the same application more than once`
  - `Application is not platform-scoped`
  - `Another version of the application is already entitled` (entitle)
  - `Invalid applications provided for platform upgrade` (no entitled version, or version not higher)
  - `Invalid applications provided for platform revoke` (a different version is entitled than the one requested)
  - `Platform application upgrade is incompatible with dependent applications` (upgrade blocked by dependent platform
    or tenant applications)
  - `Platform applications have dependents` (revoke blocked by a dependent platform application)
  - `Platform application revoke is incompatible with tenant dependent applications` (revoke blocked by a dependent
    tenant application; each violation names the dependent application and its tenant)
  - `The following platform application dependencies must be entitled first`
  - `Tenant request contains platform-scoped applications` (tenant entitle, upgrade or desired-state write). The
    response names each rejected application id. Entitle and desired state end the flow in `cancelled`; upgrade always
    runs with `ignoreErrors=true`, so its flow ends in `failed`.
- `409` with `Retry-After` when the platform lock is held; see [Platform Operation Lock](platform-entitlement-lock.md).

## Dependencies and interactions
Depends on mgr-applications to read application descriptors. `POST` and `PUT` require
`mgr-applications.applications.collection.get` and `mgr-applications.applications.item.validate`. `DELETE` requires
only `mgr-applications.applications.collection.get`; descriptors are loaded to verify scope, but no validation of
the descriptor content is performed during revoke.
No tenant, discovery or module permissions are needed, since no tenant is involved and no modules are installed.
