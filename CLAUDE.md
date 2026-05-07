# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

@.clinerules/general.md
@.clinerules/network.md
@.clinerules/cli.md
@.clinerules/storage.md

## Repo layout

This is an npm workspaces monorepo (workspaces: `.`, `cli`) with three build targets sharing a single core in `src/`:

- **VSCode extension** (root) — entry `src/extension.ts`, packaged to `dist/`. The webview is loaded from `webview-ui/`.
- **CLI** (`cli/`) — React Ink terminal UI that reuses the same `src/core` (Controller, Task, API handlers) via `src/standalone/cline-core.ts` and a `vscode-shim`. See `.clinerules/cli.md`.
- **Webview UI** (`webview-ui/`) — Vite + React frontend rendered inside the VSCode webview. Talks to core over a gRPC-like message bus generated from `proto/`.

The core (`src/`) is host-agnostic. Anything VSCode-specific lives behind the `HostProvider` abstraction in `src/hosts/` (`vscode/` for the extension, `external/` for CLI/JetBrains/standalone). When adding host-side functionality, route it through `HostProvider` rather than importing `vscode` directly.

For deep architecture (Controller → Task loop, Plan/Act, MCP, checkpoints), read `.clinerules/cline-overview.md`. For protobuf workflow details, read `.clinerules/protobuf-development.md`.

## Common commands

Build and dev:
- `npm run install:all` — install root + webview deps (run after fresh clone).
- `npm run protos` — regenerate proto types into `src/shared/proto/` and `src/generated/`. **Re-run after any `.proto` change**, and after pulling if proto types look stale.
- `npm run compile` — type-check + lint + bundle the extension (the verify-build command; there is no `npm run build`).
- `npm run watch` — parallel esbuild + tsc watchers for extension dev.
- `npm run dev:webview` — Vite dev server with HMR for the webview.
- `npm run check-types` — TypeScript type-check across root, `webview-ui`, and `cli` (also runs `protos` first).

Lint / format:
- `npm run lint` — Biome lint (errors only) + proto lint.
- `npm run format:fix` — Biome write fixes for changed files.
- `npm run fix:all` — Biome write with `--unsafe` across the whole tree.

Tests:
- `npm run test:unit` — Mocha unit tests (spec globs in `.mocharc.json`: `src/**/__tests__/*.ts` and `src/test/services/**/*.test.ts`).
- `UPDATE_SNAPSHOTS=true npm run test:unit` — regenerate system-prompt snapshots after prompt/variant changes.
- `npm run test:unit -- --grep "<pattern>"` — run a single test by name (passes through to Mocha).
- `npm run test:integration` — VSCode integration tests via `@vscode/test-cli`.
- `npm run test:webview` — Vitest in `webview-ui/`.
- `npm run cli:test` — Vitest in `cli/`.
- `npm run e2e` — Playwright end-to-end tests.

CLI:
- `npm run cli:build` — runs `protos` then builds the CLI.
- `npm run cli:link` — build and `npm link` so `cline` is on your PATH.
- `npm run cli:watch` / `cli:dev` — CLI watch mode.
