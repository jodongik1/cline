# CLAUDE-ko.md

이 파일은 본 저장소에서 작업하는 Claude Code(claude.ai/code)에게 가이드를 제공하기 위한 한국어 문서입니다.
정식 가이드는 `CLAUDE.md`이며, 아래 `@.clinerules/*.md` 참조는 영어 원문 그대로 로드됩니다.

@.clinerules/general.md
@.clinerules/network.md
@.clinerules/cli.md
@.clinerules/storage.md

## 저장소 레이아웃

이 저장소는 `src/`의 단일 코어를 공유하는 세 개의 빌드 타깃을 가진 npm 워크스페이스 모노레포입니다 (워크스페이스 정의: `.`, `cli`).

- **VSCode 확장 프로그램** (루트) — 진입점 `src/extension.ts`, `dist/`로 번들링됩니다. 웹뷰는 `webview-ui/`에서 로드됩니다.
- **CLI** (`cli/`) — React Ink 기반 터미널 UI로, `src/standalone/cline-core.ts`와 `vscode-shim`을 통해 동일한 `src/core`(Controller, Task, API 핸들러)를 재사용합니다. 자세한 내용은 `.clinerules/cli.md` 참고.
- **Webview UI** (`webview-ui/`) — VSCode 웹뷰 안에 렌더링되는 Vite + React 프론트엔드. `proto/`에서 생성된 gRPC 형식 메시지 버스로 코어와 통신합니다.

코어(`src/`)는 호스트 비종속적입니다. VSCode 전용 코드는 `src/hosts/`의 `HostProvider` 추상화 뒤에 위치합니다(`vscode/`는 확장용, `external/`는 CLI/JetBrains/standalone용). 호스트 측 기능을 추가할 때는 `vscode`를 직접 import 하지 말고 `HostProvider`를 통해 라우팅해야 합니다.

심층 아키텍처(Controller → Task 루프, Plan/Act, MCP, 체크포인트)는 `.clinerules/cline-overview.md`를 참고하세요. protobuf 워크플로 세부 사항은 `.clinerules/protobuf-development.md`를 참고하세요.

## 자주 쓰는 명령어

빌드 및 개발:
- `npm run install:all` — 루트 + 웹뷰 의존성을 설치합니다 (clone 직후 1회 실행).
- `npm run protos` — proto 타입을 `src/shared/proto/`와 `src/generated/`에 재생성합니다. **`.proto` 변경 후, 그리고 pull 이후 proto 타입이 오래되어 보일 때마다 다시 실행해야 합니다.**
- `npm run compile` — 타입 체크 + 린트 + 확장 번들링 (빌드 검증용 명령. `npm run build`는 존재하지 않습니다).
- `npm run watch` — 확장 개발용 esbuild + tsc 워처 병렬 실행.
- `npm run dev:webview` — 웹뷰용 Vite 개발 서버(HMR 포함).
- `npm run check-types` — 루트, `webview-ui`, `cli` 전반의 TypeScript 타입 체크 (먼저 `protos`도 실행).

린트 / 포맷:
- `npm run lint` — Biome 린트(에러만) + proto 린트.
- `npm run format:fix` — 변경된 파일에 대해 Biome 자동 수정.
- `npm run fix:all` — 트리 전체에 대해 `--unsafe` 옵션으로 Biome 자동 수정.

테스트:
- `npm run test:unit` — Mocha 유닛 테스트 (spec glob은 `.mocharc.json`: `src/**/__tests__/*.ts`, `src/test/services/**/*.test.ts`).
- `UPDATE_SNAPSHOTS=true npm run test:unit` — 시스템 프롬프트/배리언트 변경 후 스냅샷 재생성.
- `npm run test:unit -- --grep "<pattern>"` — 이름으로 단일 테스트 실행 (Mocha로 그대로 전달).
- `npm run test:integration` — `@vscode/test-cli`를 통한 VSCode 통합 테스트.
- `npm run test:webview` — `webview-ui/`의 Vitest.
- `npm run cli:test` — `cli/`의 Vitest.
- `npm run e2e` — Playwright 엔드 투 엔드 테스트.

CLI:
- `npm run cli:build` — `protos`를 먼저 실행한 뒤 CLI를 빌드합니다.
- `npm run cli:link` — 빌드 후 `npm link`로 `cline`을 PATH에 등록합니다.
- `npm run cli:watch` / `cli:dev` — CLI watch 모드.
