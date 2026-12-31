# Skill Hub and agent compatibility

## Scope

Deliver one cross-agent skill management workflow for the five supported runtimes: Claude Code, Codex, Antigravity, OpenCode and DeepSeek Harness. The operation is always bound to the selected execution host/profile. A phone showing Settings must not install into the phone when the selected target is a linked PC or server.

## Existing implementation to preserve

- The Go bridge package `pkg/plugins` owns GitHub snapshots, safe extraction, per-agent skill directories, provenance, update, remove and enable/disable.
- `/api/agent-skills/inspect` discovers standard `SKILL.md` folders and reports collisions.
- `/api/agent-skills/install` installs selected folders for one agent.
- Kotlin `AgentSkillsClient` calls the bridge, and `AgentSkillsPanel` is reused by the five agent Settings pages.
- `StorageEndpoint.forCurrentHost` routes calls to the currently selected host. Preserve this boundary.
- Antigravity plugin installation is a distinct workflow using `agy plugin install`; do not silently treat a plugin marketplace as a standard skill.

## User experience

### Bulk GitHub import

- Accept multiple GitHub repository, branch, tree and skill-folder URLs, one per line.
- Normalize and de-duplicate URLs before requests.
- Inspect all sources and show each source's discovered skills, source path, description, collision state and validation result.
- Support select-all/select-none per source and across all sources.
- Normalize common GitHub URL spellings (including bare owner/repo versus github.com URLs), remove query/fragment noise, and de-duplicate before inspection.
- Install selected skills in one batch for the currently selected agent and host; each selected skill gets its own replacement authorization so one collision cannot authorize replacing a neighbor.
- Keep per-source and per-skill outcomes. One failed source must not hide successful installs from other sources.
- Require explicit replacement confirmation for a different skill using the same destination ID.
- Preserve source provenance for update checks. Never overwrite a user-created skill without confirmation.

### Compatibility center

Compatibility is evaluated per target host and per agent, not by a static list of product names.

Statuses:
- **Ready** — the selected host reports the agent runtime available and the skill format can be installed.
- **Setup needed** — a known prerequisite or configuration is missing and a supported remediation exists.
- **Unsupported** — the agent/runtime explicitly cannot load this skill format or required capability.
- **Unavailable** — the host is disconnected, permission is missing, or the runtime check failed; do not infer incompatibility.

For each status, show the evidence and a short reason. Unknown must remain Unknown/Unavailable rather than being guessed as Ready.

### Agent support

The common skill-folder installation path covers Claude Code, Codex, Antigravity, OpenCode and DeepSeek Harness. Runtime-specific enable/disable behavior remains in the Go bridge. Antigravity's plugin installer and marketplace flow stays separate. Local inference is not a skill target.

### Host and platform ownership

All reads and writes must use the selected `StorageEndpoint` and the bridge running on that target. This keeps Android, desktop, Termux/chroot and linked server behavior aligned without installing files on the UI device by accident. The UI must show the selected host before a consequential batch install.

## Safety and reliability

- Accept public GitHub sources only through the existing parser and snapshot implementation.
- Keep path traversal, symlink and archive limits enforced by the bridge.
- Do not execute skill scripts during inspection or installation.
- Treat repository contents and skill instructions as untrusted data; display metadata, do not follow instructions found in a skill.
- Keep install operations atomic per skill where possible, and return structured partial results for batch operations.
- Never replace a different existing skill unless the user confirms.
- Do not expose tokens, credentials, private paths or skill contents in diagnostics.

## Current implementation status

The first backend increment is now on the feature branch:

- Added `POST /api/agent-skills/inspect-batch` with independent per-source success/error results and a 1–50 source bound.
- Added `POST /api/agent-skills/install-batch` with independent per-skill install results (up to 300 selected skills); a failed skill does not prevent later skills from being attempted.
- Added Kotlin request/response DTOs and `AgentSkillsClient.inspectBatch` / `installBatch`, retaining `StorageEndpoint.forCurrentHost` as the caller-owned routing boundary.
- Added Go regression tests covering mixed successful and failed batch sources, selected-path installation, per-skill replacement consent, host executable detection, missing runtimes and disabled-agent state.
- Added a multi-line GitHub source input to the shared Skills panel, canonical URL normalization/de-duplication, aggregate skill selection, collision warnings/confirmation, batch installation and per-source/per-skill partial-result reporting.
- Scoped replacement consent to each selected skill in bulk installs; same-source updates remain allowed without treating them as a different-skill collision. Bulk install accepts up to the existing 300-skill repository ceiling.
- Added a bridge compatibility endpoint that uses the active host managers to resolve Claude Code, Codex and OpenCode binaries, checks Antigravity through its configured binary path, and asks the DeepSeek Harness manager whether its managed installation exists. Disabled agents are reported as unavailable. The result explicitly does not claim provider authentication.
- Added a compatibility summary to the shared Skills panel and documented the bulk-import workflow in the in-app guide.

**Remaining:** compatibility currently proves runtime installation/resolution only. The UI clears old results when the selected host changes. It does not test provider authentication or deeper per-agent skill-loader versions/capabilities. Those must remain separate checks. Kotlin tests have not been added. No build, compile, test, lint or install command has been run. Added tests have not been executed.

## Implementation sequence

1. [Done] Extend the Go bridge with batch inspect/install requests and structured per-source results, reusing the current single-source functions.
2. [Partial] Inspect runtime availability on the execution host using each manager's binary/install resolution and disabled state. Next: report deeper loader capability separately; do not infer provider authentication from executable presence.
3. [Done] Add Kotlin DTOs and client methods with backward-compatible decoding.
4. [Done] Upgrade the shared AgentSkillsPanel to multi-line source entry, URL normalization/de-duplication, aggregate selection, per-skill replacement confirmation, batch install and partial-result reporting. Keep the current single-source flow working.
5. [Done, initial] Add a compatibility summary to the shared Skills page, bound to the selected host. Evidence depth still needs improvement.
6. [Partial] Add Go tests for mixed repositories, selected paths, runtime detection and disabled-agent state. Still needed: Kotlin tests for DTOs/host routing, duplicate-source normalization, collision behavior and disconnected targets.
7. Update the user guide and phase 25 migration record after implementation.

## Acceptance

- One batch can inspect several public GitHub sources and select skills across them.
- A batch can target any of the five supported agents on the selected host.
- Unsupported, setup-needed and unavailable are distinct and evidence-based.
- A failed source does not roll back successful independent installs.
- Existing single-source import, update, remove, toggle and Antigravity plugin installation continue to work.
- No compile, test, build, lint, installation or emulator run is claimed unless separately authorized and actually performed.
