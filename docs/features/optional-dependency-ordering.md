---
feature_id: optional-dependency-ordering
title: Optional Dependency Ordering
updated: 2026-12-11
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
- Transitive dependencies are honored. A hint is redundant, and is neither added nor logged, when the consumer already reaches the provider through a chain of declared dependencies or previously accepted hints. For example, if `app-reports` depends on `app-catalog`, which depends on `app-core`, an optional hint from `app-reports` to `app-core` changes nothing and the order is unchanged.
- On REVOKE the hinted order is reversed, so a consumer is revoked before its provider.
- A desired-state request never orders a revoke against an entitle or upgrade of the same request.
- Hints apply to backend and UI modules. The deprecated-module revoke graph is not hinted.
- Hard cycles keep their current behaviour: modules in a module cycle are installed together, and an application cycle still fails the request.

## Ordering examples

The diagrams are Mermaid and render on GitHub. Read them top to bottom: each level or layer runs after the one above it, and items in the same level run in parallel. An arrow points from the item that runs first to the item that runs after it. A solid arrow is a declared `requires` or application `dependencies`; a dashed arrow is an ordering hint from `optional`. Grey boxes are unchanged modules, which the operation does not migrate.

### Mode variations

```mermaid
flowchart LR
  start(["Build ordering for a request"]) --> mode{"ENTITLEMENT_ORDERING_OPTIONAL_HINTS_MODE"}
  mode -->|OFF| off["Execute baseline order"]
  mode -->|SHADOW| shadow["Execute baseline order"]
  shadow --> diff["Compute hinted order and log the difference"]
  mode -->|ON| on["Execute hinted order"]
```

| Mode | Executed order | Hints computed | Logging | Effect on the flow |
|------|----------------|----------------|---------|--------------------|
| `OFF` (default) | Baseline: `requires` and application `dependencies` only | No | None | None |
| `SHADOW` | Baseline | Yes, only to compare | INFO `[optional-hints][shadow]` line when the order would change; WARN for dropped hints | None; a failed shadow computation is logged as WARN and ignored |
| `ON` | Hinted order | Yes, plus the baseline to report the moves | INFO `[optional-hints][on]` line when the order differs from the baseline, listing the moved modules or applications; WARN for dropped hints; DEBUG for each accepted edge | The consumer waits for its provider; if the provider fails, the consumer is skipped |

The module example of case 1 below, in each mode:

| Level | `OFF` (executed) | `SHADOW` (executed) | `ON` (executed) |
|-------|------------------|---------------------|-----------------|
| 0 | mod-catalog, mod-locations, mod-search | mod-catalog, mod-locations, mod-search | mod-catalog, mod-locations |
| 1 | mod-loans | mod-loans | mod-loans, mod-search |
| 2 | mod-reports | mod-reports | mod-reports |

In `SHADOW`, case 1 logs one INFO line (scope is the application, entitlement type and module type):

`[optional-hints][shadow] scope=app-library-1.0.0 entitle MODULE baseline 3 levels, hinted 3 levels; 1 moved: mod-search from level 0 to level 1`

How to read it:
- `baseline 3 levels, hinted 3 levels`: number of levels (modules) or layers (applications) in the ordering without hints and with hints. Level 0 runs first.
- `1 moved`: number of modules or applications that are in a different level or layer in the hinted ordering.
- `mod-search from level 0 to level 1`: for each moved id, its level in the baseline and its level in the hinted ordering. An id that is in only one ordering shows `absent` for the missing side.

In `ON`, case 3 logs one WARN per graph build:

`[optional-hints] scope=app-library-1.0.0 entitle MODULE mode=ON dropped 1 hint edge(s) that would create a cycle: mod-search -> mod-locations ([locations])`

### Module ordering within an application

**1. Optional provider is ordered first (ENTITLE).** app-library-1.0.0 is entitled with five modules. mod-search declares `optional locations 2.0` and has no hard dependencies, so without the hint it runs in level 0 next to mod-locations. The hint moves it to level 1, after mod-locations.

```mermaid
flowchart TB
  subgraph L0["Level 0: runs first"]
    catalog["mod-catalog"]
    locations["mod-locations"]
  end
  subgraph L1["Level 1"]
    loans["mod-loans"]
    search["mod-search"]
  end
  subgraph L2["Level 2: runs last"]
    reports["mod-reports"]
  end
  catalog -->|"catalog 1.0"| loans
  loans -->|"loans 1.0"| reports
  locations -.->|"hint: optional locations 2.0"| search
```

**2. A hint shifts the dependents too (ENTITLE).** mod-locations requires mod-config, and mod-search requires mod-catalog and optionally uses locations 2.0. Without the hint, mod-locations and mod-search both run in level 1. With the hint, mod-search waits for mod-locations and moves to level 2, and mod-reports, which requires mod-search, moves to level 3.

```mermaid
flowchart TB
  subgraph L0["Level 0"]
    config["mod-config"]
    catalog["mod-catalog"]
  end
  subgraph L1["Level 1"]
    locations["mod-locations"]
  end
  subgraph L2["Level 2"]
    search["mod-search"]
  end
  subgraph L3["Level 3: runs last"]
    reports["mod-reports"]
  end
  config -->|"config 1.0"| locations
  catalog -->|"catalog 1.0"| search
  locations -.->|"hint: optional locations 2.0"| search
  search -->|"search 1.0"| reports
```

**3. A hint that would close a cycle is dropped (ENTITLE).** mod-search requires mod-catalog, mod-locations requires mod-search, and mod-reports requires mod-locations. Because mod-locations already depends on mod-search, mod-search cannot also wait for mod-locations. The hint is dropped, the executed order is the same as OFF, and ON logs the WARN shown above.

```mermaid
flowchart TB
  subgraph L0["Level 0"]
    catalog["mod-catalog"]
    notes["mod-notes"]
  end
  subgraph L1["Level 1"]
    search["mod-search"]
  end
  subgraph L2["Level 2"]
    locations["mod-locations"]
  end
  subgraph L3["Level 3"]
    reports["mod-reports"]
  end
  catalog -->|"catalog 1.0"| search
  search -->|"search 1.0"| locations
  locations -->|"locations 2.0"| reports
  locations -.->|"dropped: would close a cycle"| search
```

**4. UPGRADE: only changed modules create hints.** mod-search and mod-reports are upgraded; mod-catalog, mod-locations and mod-loans are unchanged. mod-search requires mod-catalog, and mod-loans requires it too. mod-reports declares optional `search 1.0`, which is provided by an upgraded module, so the hint is created and mod-reports runs after mod-search. Its optional `locations 2.0` points to an unchanged provider, so no edge is created for it. Without the hint, mod-reports would run in level 0 with the unchanged modules.

```mermaid
flowchart TB
  subgraph L0["Level 0"]
    catalog["mod-catalog (unchanged)"]
    locations["mod-locations (unchanged)"]
  end
  subgraph L1["Level 1"]
    loans["mod-loans (unchanged)"]
    search["mod-search (upgraded)"]
  end
  subgraph L2["Level 2"]
    reports["mod-reports (upgraded)"]
  end
  catalog -->|"catalog 1.0"| loans
  catalog -->|"catalog 1.0"| search
  search -.->|"hint: optional search 1.0"| reports
  classDef changed fill:#dbeafe,stroke:#1d4ed8,color:#1e3a8a;
  classDef unchanged fill:#f3f4f6,stroke:#9ca3af,color:#374151;
  class search,reports changed;
  class catalog,locations,loans unchanged;
```

**5. REVOKE runs the hinted order in reverse.** All five modules of case 1 are revoked. The levels run in reverse, so mod-search, the consumer, is revoked before mod-locations.

```mermaid
flowchart TB
  subgraph R0["Revoke level 0: runs first"]
    reports["mod-reports"]
  end
  subgraph R1["Revoke level 1"]
    loans["mod-loans"]
    search["mod-search"]
  end
  subgraph R2["Revoke level 2: runs last"]
    catalog["mod-catalog"]
    locations["mod-locations"]
  end
  reports -->|"loans 1.0"| loans
  loans -->|"catalog 1.0"| catalog
  search -.->|"hint: optional locations 2.0"| locations
```

### Application ordering across applications

Application arrows are solid for application `dependencies` (matched by application name). A dashed arrow is a hint from a module's `optional` interface; it exists only when the provider's application is in the same request and the consumer module is changed.

**6. Optional provider in another application is ordered first (ENTITLE).** mod-reports in app-reports-1.0.0 declares `optional ledger 1.0`, which mod-ledger in app-finance-1.0.0 provides. Without the hint both applications run in layer 0. With the hint app-reports moves to layer 1. app-library-1.0.0 stays in layer 1 because it depends on app-core-1.0.0.

```mermaid
flowchart TB
  subgraph L0["Layer 0: runs first"]
    core["app-core-1.0.0<br/>mod-config"]
    finance["app-finance-1.0.0<br/>mod-ledger, mod-budget"]
  end
  subgraph L1["Layer 1"]
    library["app-library-1.0.0<br/>mod-catalog, mod-loans"]
    reports["app-reports-1.0.0<br/>mod-reports, mod-dashboards"]
  end
  core -->|"application dependency"| library
  finance -.->|"hint: mod-reports optional ledger 1.0"| reports
```

**7. A hint that would close an application cycle is dropped (ENTITLE).** app-reports-1.0.0 depends on app-finance-1.0.0. mod-audit in app-finance declares `optional dashboards 1.0`, provided by mod-dashboards in app-reports. Using that hint would make app-finance wait for app-reports, which waits for app-finance. The hint is dropped and the layers equal OFF.

```mermaid
flowchart TB
  subgraph L0["Layer 0"]
    core["app-core-1.0.0<br/>mod-config"]
    finance["app-finance-1.0.0<br/>mod-ledger, mod-audit"]
  end
  subgraph L1["Layer 1"]
    library["app-library-1.0.0<br/>mod-catalog"]
    reports["app-reports-1.0.0<br/>mod-dashboards, mod-reports"]
  end
  core -->|"application dependency"| library
  finance -->|"application dependency"| reports
  reports -.->|"dropped hint: mod-audit optional dashboards 1.0"| finance
```

**8. UPGRADE: an unchanged consumer creates no edge.** app-reports-1.0.0 is in the request because mod-dashboards is upgraded, but mod-reports in it is unchanged. mod-reports declares `optional ledger 1.0`, and mod-ledger is upgraded, but the consumer is not migrated, so no edge is created. The layers are the same in all modes.

```mermaid
flowchart TB
  subgraph L0["Layer 0"]
    core["app-core-1.0.0 (changed)<br/>mod-config"]
    finance["app-finance-1.0.0 (changed)<br/>mod-ledger"]
    reports["app-reports-1.0.0 (changed)<br/>mod-dashboards; mod-reports (unchanged)"]
  end
  subgraph L1["Layer 1"]
    library["app-library-1.0.0 (changed)<br/>mod-catalog"]
  end
  core -->|"application dependency"| library
  finance -.->|"no edge: mod-reports is unchanged"| reports
  linkStyle 1 stroke:#9ca3af,color:#6b7280
```

**9. REVOKE runs the layers in reverse.** All four applications are revoked. The hinted layers run in reverse: app-library-1.0.0 and app-reports-1.0.0 are revoked first, then app-core-1.0.0 and app-finance-1.0.0. app-reports is therefore revoked before app-finance, its hint provider.

```mermaid
flowchart TB
  subgraph R0["Revoke layer 0: runs first"]
    library["app-library-1.0.0"]
    reports["app-reports-1.0.0"]
  end
  subgraph R1["Revoke layer 1: runs last"]
    core["app-core-1.0.0"]
    finance["app-finance-1.0.0"]
  end
  library -->|"application dependency"| core
  reports -.->|"hint: mod-reports optional ledger 1.0"| finance
```

**10. Transitive dependency makes a hint redundant (ENTITLE).** app-reports-1.0.0 depends on app-library-1.0.0, which depends on app-catalog-1.0.0, which depends on app-core-1.0.0. mod-reports declares `optional config 1.0`, provided by mod-config in app-core. That hint would order app-reports after app-core, but the chain already does, so it is redundant: it is not added and not logged, and the layers equal OFF.

```mermaid
flowchart TB
  subgraph L0["Layer 0: runs first"]
    core["app-core-1.0.0<br/>mod-config"]
  end
  subgraph L1["Layer 1"]
    catalog["app-catalog-1.0.0<br/>mod-catalog"]
  end
  subgraph L2["Layer 2"]
    library["app-library-1.0.0<br/>mod-loans"]
  end
  subgraph L3["Layer 3: runs last"]
    reports["app-reports-1.0.0<br/>mod-reports"]
  end
  core -->|"application dependency"| catalog
  catalog -->|"application dependency"| library
  library -->|"application dependency"| reports
  core -.->|"redundant hint: mod-reports optional config 1.0"| reports
```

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

SHADOW review: before `ON` is set, run `SHADOW` during an entitle or upgrade of a full platform release in a lower environment. Each `[optional-hints][shadow]` INFO line gives the number of levels (modules) or layers (applications) in the baseline and in the hinted ordering, and for every moved id its level or layer before and after the hints (see the reading guide in the examples). Review each changed ordering and each dropped hint. The review fails only if hints change an outcome decided by hard edges, if the shadow computation fails, or if hints invert the core-first order of applications. There is no numeric duration threshold.

Logging: one aggregated WARN per graph build lists the dropped hint edges (consumer -> provider and the optional interfaces that produced them), capped at 50 entries. In `ON`, one INFO line per graph build lists the moved ids with the same wording as SHADOW (`[optional-hints][on] scope=... baseline N levels, hinted M levels; K moved: <id> from level a to level b`); it is not logged when the order is unchanged. Accepted and dropped edges are logged per edge at DEBUG.
