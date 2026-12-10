---
feature_id: optional-dependency-ordering
title: Optional Dependency Ordering
updated: 2026-12-10
---

# Optional Dependency Ordering

## What it does

A module can declare interfaces it uses only when they are present in its `optional` list. When an operation installs, upgrades or revokes modules, the ordering can place a compatible provider of such an interface before the consumer that declares it, so the consumer's tenant call reaches the provider at its new version. The ordering applies to modules inside one application and to applications of the same request. The behaviour is controlled by `ENTITLEMENT_ORDERING_OPTIONAL_HINTS_MODE`: it is off by default, and in `SHADOW` mode the difference is logged without changing the order.

## Why it exists

A consumer module such as `mod-fqm-manager` can call another module, for example `locations`, from its upgrade migration without declaring it as `requires`. When both modules are upgraded in one operation, the consumer can run before the provider and call the old version (MGRENTITLE-231).

## Entry point(s)

The ordering is applied to every operation that builds its module and application layers:

| Method | Path | Operation |
|--------|------|-----------|
| POST | `/entitlements` | Install applications for a tenant |
| PUT | `/entitlements` | Upgrade applications for a tenant |
| DELETE | `/entitlements` | Revoke applications for a tenant |
| PUT | `/entitlements/state` | Apply a desired state of application entitlements |
| POST | `/entitlements/platform` | Install a platform application |
| PUT | `/entitlements/platform` | Upgrade a platform application |

The mode is read when a flow is created. A flow that started before a mode change keeps the order it was created with.

## Business rules and constraints

- A provider is used only if it provides a compatible version of the optional interface, with the same rule as for `requires`. An incompatible or absent provider creates no edge and never blocks a consumer.
- The provider and the consumer must both be changed by the operation:
  - ENTITLE: every module of the requested application, because there is no previously installed descriptor;
  - UPGRADE: the module id differs from the installed one;
  - REVOKE: the module is part of the revoke set.
  An unchanged consumer is not migrated, so ordering it would only delay other work.
- Across applications, the provider's application must be in the same request.
- Declared `requires` and declared application `dependencies` always win. A hint that would close a cycle, directly or through other edges, is dropped. Candidates are processed in a stable order (consumer id, then provider id), so the same input always drops the same hint.
- On REVOKE the hinted order is reversed, so a consumer is revoked before its provider.
- A desired-state request never orders a revoke against an entitle or upgrade of the same request.
- Hints apply to backend and UI modules. The deprecated-module revoke graph is not hinted.
- Hard cycles keep their current behaviour: modules in a module cycle are installed together, and an application cycle still fails the request.

## Error behavior

- An error while evaluating one optional reference is logged at ERROR. That reference is skipped and the remaining hints still apply. Any other error in the ordering or the flow fails the entitlement as before.
- If the provider is ordered first and its tenant call fails, its consumer is skipped and never runs, as for a hard `requires`. This is the one behaviour change, and it is visible only with `ENTITLEMENT_ORDERING_OPTIONAL_HINTS_MODE=ON`. The request outcome depends on `ignoreErrors`:
  - `ignoreErrors=false` (fail-fast): the flow is cancelled, stages that already ran are rolled back, and the flow status is `CANCELLED`, as before.
  - `ignoreErrors=true`: the flow status is `FAILED` and stages that already ran are kept. Without the hint the consumer would have run in parallel with the provider and stayed upgraded.
- `SHADOW` never fails a flow. A failure of the shadow computation is logged as WARN and ignored.

## Configuration (if applicable)

| Variable | Purpose |
|----------|---------|
| `ENTITLEMENT_ORDERING_OPTIONAL_HINTS_MODE` (property `application.entitlement-ordering.optional-hints.mode`) | Mode of the ordering hints: `OFF` (default) ignores module `optional` interfaces; `SHADOW` computes the hinted ordering, executes the current ordering and logs the difference; `ON` executes the ordering with hints. |

Rollout: keep `OFF` in the release. Run `SHADOW` in lower environments and then in production for a release cycle, review the logged differences, then set `ON` per environment. Remove the flag one release after stable behaviour.

SHADOW review: before `ON` is set, run `SHADOW` during an entitle or upgrade of a full platform release in a lower environment. Each `[optional-hints][shadow]` INFO line lists the number of levels (modules) or layers (applications) before and after and every id whose level changed. Review each changed ordering and each dropped hint. The review fails only if hints change an outcome decided by hard edges, if the shadow computation fails, or if hints invert the core-first order of applications. There is no numeric duration threshold.

Logging: one aggregated WARN per graph build lists the dropped hint edges (consumer -> provider and the optional interfaces that produced them), capped at 50 entries. Accepted and dropped edges are logged per edge at DEBUG.
