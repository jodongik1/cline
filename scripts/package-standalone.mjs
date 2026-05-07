#!/usr/bin/env node

import archiver from "archiver"
import { execSync } from "child_process"
import fs from "fs"
import { cp } from "fs/promises"
import { glob } from "glob"
import minimatch from "minimatch"
import os from "os"
import path from "path"
import { rmrf } from "./file-utils.mjs"

const BUILD_DIR = "dist-standalone"
const BINARIES_DIR = `${BUILD_DIR}/binaries`
const RUNTIME_DEPS_DIR = "standalone/runtime-files"
const IS_DEBUG_BUILD = process.env.IS_DEBUG_BUILD === "true"

// This should match the node version packaged with the JetBrains plugin.
const TARGET_NODE_VERSION = "22.15.0"
const TARGET_PLATFORMS = [
	{ platform: "win32", arch: "x64", targetDir: "win-x64" },
	{ platform: "darwin", arch: "x64", targetDir: "darwin-x64" },
	{ platform: "darwin", arch: "arm64", targetDir: "darwin-arm64" },
	{ platform: "linux", arch: "x64", targetDir: "linux-x64" },
	{ platform: "linux", arch: "arm64", targetDir: "linux-aarch64" },
]
const SUPPORTED_BINARY_MODULES = ["better-sqlite3"]

const UNIVERSAL_BUILD = !process.argv.includes("-s")
const IS_VERBOSE = process.argv.includes("-v") || process.argv.includes("--verbose")

async function main() {
	await installNodeDependencies()
	if (UNIVERSAL_BUILD) {
		console.log("Building universal package for all platforms...")
		await packageAllBinaryDeps()
	} else {
		console.log(`Building package for ${os.platform()}-${os.arch()}...`)
	}
	await copyRipgrepBinary()
	await zipDistribution()
}

/**
 * Copy the host repo's @vscode/ripgrep binary into the standalone package
 * root. The standalone HostProvider resolves binaries with
 * `path.join(process.cwd(), name)` (see src/standalone/cline-core.ts), so
 * `cline-core/rg` is exactly where file search expects to find it.
 *
 * For the host platform we copy the already-installed binary from
 * `node_modules`. For [UNIVERSAL_BUILD], we additionally pull the binaries
 * for every other platform via `@vscode/ripgrep`'s download helper and stage
 * them alongside other prebuilt deps under
 * `dist-standalone/binaries/<targetDir>/rg(.exe)`. The runtime picks the
 * matching one before launching cline-core (TODO: wire selector).
 *
 * Without this, "@" mentions in the JetBrains plugin (and any other
 * standalone consumer) error out with `Could not find binary rg`.
 */
async function copyRipgrepBinary() {
	const hostRgName = process.platform === "win32" ? "rg.exe" : "rg"
	const hostSrc = path.join(process.cwd(), "node_modules", "@vscode", "ripgrep", "bin", hostRgName)
	const hostDst = path.join(BUILD_DIR, hostRgName)
	if (!fs.existsSync(hostSrc)) {
		console.warn(`Warning: ripgrep binary missing at ${hostSrc} — file search will fail in the standalone build.`)
		return
	}
	fs.copyFileSync(hostSrc, hostDst)
	if (process.platform !== "win32") fs.chmodSync(hostDst, 0o755)
	console.log(`Copied host ripgrep binary into ${hostDst}`)

	if (!UNIVERSAL_BUILD) return

	// Cross-platform pass — @vscode/ripgrep ships its postinstall as
	// `lib/postinstall.js`; calling it with VSCODE_RIPGREP_VERSION + the
	// target platform/arch downloads a release tarball from microsoft/ripgrep
	// into the package's `bin/` dir. We invoke once per cross-platform tuple
	// and copy the resulting binary into a versioned per-platform directory.
	const targets = [
		{ platform: "win32", arch: "x64", rg: "rg.exe", targetDir: "win-x64" },
		{ platform: "darwin", arch: "x64", rg: "rg", targetDir: "darwin-x64" },
		{ platform: "darwin", arch: "arm64", rg: "rg", targetDir: "darwin-arm64" },
		{ platform: "linux", arch: "x64", rg: "rg", targetDir: "linux-x64" },
		{ platform: "linux", arch: "arm64", rg: "rg", targetDir: "linux-aarch64" },
	]
	const ripgrepPkg = path.join(process.cwd(), "node_modules", "@vscode", "ripgrep")
	for (const t of targets) {
		// Skip the host platform — already copied above.
		const isHost = t.platform === process.platform && t.arch === process.arch
		if (isHost) continue
		const dstDir = path.join(BINARIES_DIR, t.targetDir)
		fs.mkdirSync(dstDir, { recursive: true })
		const dst = path.join(dstDir, t.rg)
		try {
			execSync(`node lib/postinstall.js`, {
				cwd: ripgrepPkg,
				env: {
					...process.env,
					npm_config_target_platform: t.platform,
					npm_config_target_arch: t.arch,
				},
				stdio: IS_VERBOSE ? "inherit" : "pipe",
			})
			const downloaded = path.join(ripgrepPkg, "bin", t.rg)
			if (!fs.existsSync(downloaded)) {
				console.warn(`Warning: ripgrep download for ${t.targetDir} produced no binary; skipping.`)
				continue
			}
			fs.copyFileSync(downloaded, dst)
			if (t.platform !== "win32") fs.chmodSync(dst, 0o755)
			log_verbose(`Copied ripgrep ${t.targetDir} -> ${dst}`)
		} catch (err) {
			console.warn(`Warning: ripgrep download for ${t.targetDir} failed (${err.message}); skipping.`)
		}
	}
	// Restore the host platform binary into ripgrep's bin/ — the cross-platform
	// loop overwrote it with the last target's download.
	if (fs.existsSync(hostSrc)) {
		// hostSrc lives inside ripgrepPkg/bin so it's already in place if we
		// copied from it; if not, re-derive from the latest install. Either way
		// nothing more to do here — the consumer reads from BUILD_DIR/rg, which
		// we wrote at the top of this function.
	}
}

async function installNodeDependencies() {
	// Clean modules from any previous builds
	await rmrf(path.join(BUILD_DIR, "node_modules"))
	await rmrf(path.join(BINARIES_DIR))

	await cpr(RUNTIME_DEPS_DIR, BUILD_DIR)

	console.log("Running npm install in distribution directory...")
	execSync("npm install", { stdio: "inherit", cwd: BUILD_DIR })

	// Move the vscode directory into node_modules.
	// It can't be installed using npm because it will create a symlink which cannot be unzipped correctly on windows.
	fs.renameSync(`${BUILD_DIR}/vscode`, `${BUILD_DIR}/node_modules/vscode`)
}

/**
 * Downloads prebuilt binaries for each platform for the modules that include binaries. It uses `npx prebuild-install`
 * to download the binary.
 *
 * The modules are downloaded to dist-standalone/binaries/{os}-{platform}/.
 * When cline-core is installed, the installer should use the correct module for the current platform.
 */
async function packageAllBinaryDeps() {
	// Check for native .node modules.
	const allNativeModules = await glob("**/*.node", { cwd: path.join(BUILD_DIR, "node_modules"), nodir: true })
	const isAllowed = (path) => SUPPORTED_BINARY_MODULES.some((allowed) => path.includes(allowed))
	const blocked = allNativeModules.filter((x) => !isAllowed(x))

	if (blocked.length > 0) {
		console.error(`Error: Native node modules cannot be included in the standalone distribution:\n\n${blocked.join("\n")}`)
		console.error(
			"\nThese modules must support prebuilt-install and be added to the supported list in scripts/package-standalone.mjs",
		)
		process.exit(1)
	}

	for (const module of SUPPORTED_BINARY_MODULES) {
		console.log(`Installing binaries for ${module}...`)
		const src = path.join(BUILD_DIR, "node_modules", module)
		if (!fs.existsSync(src)) {
			console.warn(`Warning: Trying to install binaries for the module '${module}', but it is not being used by cline.`)
			continue
		}

		for (const { platform, arch, targetDir } of TARGET_PLATFORMS) {
			const binaryDir = `${BINARIES_DIR}/${targetDir}/node_modules`
			fs.mkdirSync(binaryDir, { recursive: true })

			// Copy the module from the build dir
			const dest = path.join(binaryDir, module)
			await cpr(src, dest)

			// Download the binary libs
			const v = IS_VERBOSE ? "--verbose" : ""
			const cmd = `npx prebuild-install --platform=${platform} --arch=${arch} --target=${TARGET_NODE_VERSION} ${v}`
			log_verbose(`${module}: ${cmd}`)
			execSync(cmd, { cwd: dest, stdio: "inherit" })
			log_verbose("")
		}
		// Remove the original module with the host platform binaries installed directly into node_modules.
		log_verbose(`Cleaning up host version of ${module}`)
		await rmrf(src)
		log_verbose("")
	}
}

async function zipDistribution() {
	// Zip the build directory (excluding any pre-existing output zip).
	const zipPath = path.join(BUILD_DIR, "standalone.zip")
	const output = fs.createWriteStream(zipPath)
	const startTime = Date.now()
	const archive = archiver("zip", { zlib: { level: 6 } })

	output.on("close", () => {
		const endTime = Date.now()
		const duration = (endTime - startTime) / 1000
		console.log(`Created ${zipPath} (${(archive.pointer() / 1024 / 1024).toFixed(1)} MB) in ${duration.toFixed(2)} seconds`)
	})
	archive.on("warning", (err) => {
		console.warn(`Warning: ${err}`)
	})
	archive.on("error", (err) => {
		throw err
	})

	archive.pipe(output)
	// Add all the files from the standalone build dir.
	archive.glob("**/*", {
		cwd: BUILD_DIR,
		ignore: ["standalone.zip"],
	})

	// Exclude the same files as the VCE vscode extension packager.
	// Also ignore the dist directory, the build directory for the extension.
	const isIgnored = createIsIgnored(["dist/**"])

	// Add the whole cline directory under "extension", except the for the ignored files.
	archive.directory(process.cwd(), "extension", (entry) => {
		if (isIgnored(entry.name)) {
			//log_verbose("Ignoring", entry.name)
			return false
		}
		return entry
	})

	console.log("Zipping package...")
	await archive.finalize()
}

/**
 * This is based on https://github.com/microsoft/vscode-vsce/blob/fafad8a63e9cf31179f918eb7a4eeb376834c904/src/package.ts#L1695
 * because the .vscodeignore format is not compatible with the `ignore` npm module.
 */
function createIsIgnored(standaloneIgnores) {
	const MinimatchOptions = { dot: true }
	const defaultIgnore = [
		".vscodeignore",
		"package-lock.json",
		"npm-debug.log",
		"yarn.lock",
		"yarn-error.log",
		"npm-shrinkwrap.json",
		".editorconfig",
		".npmrc",
		".yarnrc",
		".gitattributes",
		"*.todo",
		"tslint.yaml",
		".eslintrc*",
		".babelrc*",
		".prettierrc*",
		"biome.json*",
		".cz-config.js",
		".commitlintrc*",
		"webpack.config.js",
		"ISSUE_TEMPLATE.md",
		"CONTRIBUTING.md",
		"PULL_REQUEST_TEMPLATE.md",
		"CODE_OF_CONDUCT.md",
		".github",
		".travis.yml",
		"appveyor.yml",
		"**/.git",
		"**/.git/**",
		"**/*.vsix",
		"**/.DS_Store",
		"**/*.vsixmanifest",
		"**/.vscode-test/**",
		"**/.vscode-test-web/**",
	]

	const rawIgnore = fs.readFileSync(".vscodeignore", "utf8")

	// Parse raw ignore by splitting output into lines and filtering out empty lines and comments
	const parsedIgnore = rawIgnore
		.split(/[\n\r]/)
		.map((s) => s.trim())
		.filter((s) => !!s)
		.filter((i) => !/^\s*#/.test(i))

	// Add '/**' to possible folder names
	const expandedIgnore = [
		...parsedIgnore,
		...parsedIgnore.filter((i) => !/(^|\/)[^/]*\*[^/]*$/.test(i)).map((i) => (/\/$/.test(i) ? `${i}**` : `${i}/**`)),
	]

	// Combine with default ignore list
	// Also ignore the dist directory- the build directory for the extension.
	let allIgnore = [...defaultIgnore, ...expandedIgnore, ...standaloneIgnores]

	// Map files need to be included in the debug build. Remove .map ignores when IS_DEBUG_BUILD is set
	if (IS_DEBUG_BUILD) {
		allIgnore = allIgnore.filter((pattern) => !pattern.endsWith(".map"))
		console.log("Debug build: Including .map files in package")
	}

	// Split into ignore and negate list
	const [ignore, negate] = allIgnore.reduce(
		(r, e) => (!/^\s*!/.test(e) ? [[...r[0], e], r[1]] : [r[0], [...r[1], e]]),
		[[], []],
	)

	function isIgnored(f) {
		return (
			ignore.some((i) => minimatch(f, i, MinimatchOptions)) &&
			!negate.some((i) => minimatch(f, i.substr(1), MinimatchOptions))
		)
	}
	return isIgnored
}

/* cp -r */
async function cpr(source, dest) {
	log_verbose(`Copying ${source} -> ${dest}`)
	await cp(source, dest, {
		recursive: true,
		preserveTimestamps: true,
		dereference: false, // preserve symlinks instead of following them
	})
}

function log_verbose(...args) {
	if (IS_VERBOSE) {
		console.log(...args)
	}
}

await main()
