[中文](CONTRIBUTING.md) | [English](CONTRIBUTING.en.md)

# Contributing and Change Requirements

These requirements apply to the code, documentation, scripts, adapters, examples, and release process of the `sheep-loader` project (the main PC repository `sheep-loader` and the mobile repository `sheep-loader-android`).

## 1. Basic principles

- Small changes (typos, documentation fixes, behavior-preserving local refactors, additional tests) can be submitted directly as an issue or pull request.
- **Before starting any "large change, core change, or roadmap change", you must first notify the maintainer `sheep_mc`, explain the plan, and obtain explicit confirmation.** Do not change, merge, or release first and notify afterward.
- Urgent security vulnerabilities may be fixed with the minimal necessary change first, but the maintainer should be notified as soon as possible afterward and the change description completed.
- Before submitting, make sure no original game files, copyrighted assets, private keys, or unrelated build artifacts are brought into the repository.

## 2. Cases that require advance notice to `sheep_mc`

### 2.1 Large changes

Including but not limited to:

- Rewriting, splitting, merging, or wholly replacing project modules;
- Batch renaming, moving, or deleting large numbers of files, classes, packages, or public interfaces;
- Replacing the build system, third-party dependencies, runtime libraries, or packaging/release processes;
- Changing system-level flows such as installation, upgrade, backup, rollback, self-test, diagnostics, signing, or update checks;
- Large-scale changes to the public API, event model, data structures, mod format, or Mixin/rules semantics;
- Changes with significant impact on performance, compatibility, startup behavior, or user upgrade paths.

### 2.2 Core changes

Here, "core" only refers to **key code that determines how the loader as a whole works and how hooks/Mixins are loaded and applied**, not a blanket rule based on module directories. Typical examples include:

- Overall loader logic: Agent startup and bootstrap flow, class loading/class loader handling, mod discovery/parsing/load order and lifecycle, safe mode/startup recovery, and other main flows;
- Core hook and Mixin pipelines: core hook registration and dispatch, ASM transformation flow, Mixin bootstrap/service/config registration/application and failure handling, hook/Mixin injection point mapping;
- Runtime main skeleton: initialization/lifecycle/event main flows of `SheepRuntime` and `SheepApiRuntime`, and the overall integration between the loader and scripts/rules/overlays;
- Cross-version/cross-platform loader core contracts, and core configurations and defaults that determine the behavior of the above flows.

Criterion: **Does this change alter "how the loader starts, how mods are loaded, how hooks/Mixins are applied, or how the runtime main flow proceeds"?**
Fixing a specific feature, a single event/handler, a single adapter detail, an ordinary tool command, or documentation/tests is not a "core change"; however, if its scale or impact is large, advance notice is still required under 2.1 "large changes".

### 2.3 Roadmap changes

Including but not limited to:

- Removing, replacing, or weakening Mixin/ASM, runtime bytecode modification, the hook system, or the script/rule engine;
- Changing the PC side to "API-only / specific-platform-only", or changing the boundary of PC capabilities and cross-platform capabilities;
- Changing mod development methods, platform support strategy, compatibility commitments, or default behavior;
- Changing the project's positioning, name, package name, repository structure, or branching strategy;
- Changing the license, closed-source licensing policy, contributor agreement, or release/distribution methods;
- Starting another loader, closed-source derivative, compatibility layer, or fork that may become a replacement for or split from the official ecosystem.

## 3. Notification method and content

Notification channels (choose one; written records are recommended as well):

- Mention `@sheep-mc` in a GitHub issue or pull request;
- QQ: `2138896671` (`sheep_mc`);
- Other written channels confirmed by the maintainer.

At minimum, explain:

```text
Change type: large change / core change / roadmap change
Change content and reason:
Affected modules/files:
Compatibility impact on PC / Android / API / mod format:
Migration or rollback plan:
Test plan and risks:
Estimated time:
```

Before the maintainer confirms, do not merge core/roadmap changes on your own; the maintainer has the right to request splitting the change, adding compatibility/migration plans, adding tests, or rejecting changes that do not fit the project's open roadmap. The maintainer has the right to revert, decline to merge, or omit from future releases any core/roadmap change merged without confirmation.

## 4. Pull request requirements

- Explain what changed, why, and the scope of impact;
- Core changes must include corresponding unit tests or offline validation, and at minimum ensure `mvn test` passes;
- Changes involving the API, mod format, hooks, scripts/rules, or installation/updates must update the relevant documentation and changelog;
- Do not mix unrelated large-scale refactoring into one pull request;
- Changes that remove or bypass licenses, attribution, release guards, or security checks will not be accepted without maintainer confirmation.

## 5. Mod authors and derivative projects

- Authors of ordinary mods using the public `sheep-api`, data formats, rules, or examples do not need to report ordinary mods to `sheep_mc`.
- For forks, secondary development, or closed-source derivatives based on this project: before modifying the core or changing the technical roadmap, you must likewise notify `sheep_mc`; closed-source distribution must first obtain written authorization under `LICENSE-CLOSED-SOURCE.md`.
- Derivative versions must retain `Based on sheep-loader`, copyright notices, and license notices; they must not impersonate the official version or use the licensor's name as an endorsement; and their documentation must clearly state their unofficial status, technical differences from upstream sheep-loader, and their own feedback channels, so users do not report derivative issues to the official project.
- Matters related to release, distribution, or closed-source authorization are governed by `LICENSE`, `LICENSE-CLOSED-SOURCE.md` in the repository root and any separately signed written authorization; this file does not replace or expand the rights granted by the licenses.

## 6. Contribution licensing

Unless otherwise agreed in writing with `sheep_mc`, external contributions are provided under `GPL-3.0-or-later` by default. If you want a contribution included in the closed-source licensed version or dual-licensed distribution, you must confirm separately in writing with `sheep_mc`.
