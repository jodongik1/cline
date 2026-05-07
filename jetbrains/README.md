# Cline JetBrains plugin

A JetBrains IDE plugin that embeds the Cline coding agent. The plugin spawns
the same `cline-core` daemon used by the CLI and standalone build, then talks
to it over two gRPC channels:

- **HostBridge** — the IDE serves five host services (`Window`, `Diff`,
  `Workspace`, `Env`, `Testing`); cline-core calls them.
- **ProtoBus** — cline-core serves all `cline.*` services; the plugin (and
  later the embedded webview) calls them.

This module sits alongside the VS Code extension (`src/`) and the CLI (`cli/`),
sharing the proto definitions in `../proto`.

## Layout

```
jetbrains/
├── build.gradle.kts            # Gradle Kotlin DSL + IntelliJ Platform 2.x + protobuf-gradle-plugin
├── settings.gradle.kts
├── gradle.properties           # versions, IDE target, JDK
├── gradlew, gradle/             # wrapper (Gradle 8.10)
├── src/main/kotlin/bot/cline/jetbrains/
│   ├── core/                   # PortAllocator, ClineCoreLauncher, ClineCoreOrchestrator,
│   │                            # CoreLaunchConfig, ClineCoreService, ClineLifecycleListener
│   ├── grpc/                   # HealthChecker, HostBridgeServer
│   ├── host/                   # HostServiceProvider SPI + UnimplementedHostServices
│   ├── ui/                     # ClineToolWindowFactory (M1 status panel)
│   └── settings/               # ClineSettings (PersistentStateComponent)
├── src/main/resources/META-INF/plugin.xml
└── src/test/kotlin/bot/cline/jetbrains/...
```

Generated proto stubs land under `build/generated/source/proto/main/` —
~585 Java classes covering every service in `proto/cline/` and `proto/host/`.

## Build & test

```bash
cd jetbrains

# Run all tests (no IDE needed, no Node needed).
./gradlew test

# Build the plugin zip.
./gradlew buildPlugin
# Output: build/distributions/cline-jetbrains-<version>.zip

# Run a sandbox IDE with the plugin installed.
./gradlew runIde

# Optional: verify against multiple IDE versions
./gradlew verifyPlugin -PrunPluginVerifier=true
```

From the repo root, the helper script does the equivalent and can additionally
embed `dist-standalone/` (the cline-core daemon) inside the zip:

```bash
./scripts/build-jetbrains-artifact.sh                # plugin only
./scripts/build-jetbrains-artifact.sh --bundle-core  # plugin + cline-core
```

## Configuration

The plugin currently boots in **host-only mode** by default — it starts the
HostBridge server but does not spawn a child process. To run the full pipeline
locally:

1. Build cline-core: `npm run compile-standalone` (from the repo root).
2. In IntelliJ, point the plugin at the produced `dist-standalone/cline-core.js`
   via `ClineSettings` (programmatically for now; a settings UI is M2).

Environment variables passed to the spawned cline-core process:

| Variable               | Value                       |
|------------------------|-----------------------------|
| `PROTOBUS_ADDRESS`     | `127.0.0.1:<protoBus>`      |
| `HOST_BRIDGE_ADDRESS`  | `127.0.0.1:<hostBridge>`    |
| `CLINE_DIR`            | `~/.cline/data` (settable)  |

Ports are allocated fresh on every start by `PortAllocator`.

## Roadmap

| Milestone | Scope |
|-----------|-------|
| **M1 (this drop)** | Gradle scaffolding · proto stub generation · process / health / port primitives · HostBridge server skeleton · empty tool window with status panel · 27 unit tests |
| **M2** | JCEF-embedded `webview-ui` (PLATFORM=standalone) ↔ ProtoBus bridge |
| **M3** | IntelliJ-backed implementations of `WindowService` / `DiffService` / `WorkspaceService` / `EnvService` / `TestingService` |
| **M4** | Plan/Act mode, checkpoints, MCP, terminal integration |
| **M5** | OAuth flows, marketplace publishing, CI |

## Architectural notes

- **No IntelliJ classpath in the orchestrator.** `ClineCoreOrchestrator` and
  everything under `core/` and `grpc/` is plain Kotlin so it can be unit-tested
  with JUnit and AssertJ. Only `ClineCoreService`, the lifecycle listener, the
  tool window, and `ClineSettings` import IntelliJ APIs.
- **HostServiceProvider SPI.** Each of the five host services is wired in via a
  one-method `HostServiceProvider`. M3 will replace `UnimplementedHostServices`
  with IntelliJ-backed implementations one at a time, without touching the
  server, the orchestrator, or any tests.
- **Proto stubs come from the same `proto/` tree.** No duplication — if the
  Node side renames an RPC, this build fails fast.
