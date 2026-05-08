#!/usr/bin/env node
/**
 * Merges English baseline into every locale's namespace JSON files for keys that
 * are missing in the target locale. Existing translations in target locales are
 * preserved untouched. Extra keys in target locales (no longer in en/) are removed.
 *
 * Use this to quickly bring all 17 locales up to en/'s key tree without invoking
 * the LLM translator. The English text serves as a placeholder until proper
 * translations are added (either manually or via translate-i18n.mjs).
 *
 * Usage:
 *   node scripts/i18n-merge-baseline.mjs
 *   node scripts/i18n-merge-baseline.mjs --dry-run   # show what would change
 *   node scripts/i18n-merge-baseline.mjs --languages ko,ja
 */

import { readdir, readFile, writeFile } from "node:fs/promises"
import path from "node:path"
import { fileURLToPath } from "node:url"

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const LOCALES_DIR = path.resolve(__dirname, "../webview-ui/src/i18n/locales")
const SOURCE_LANG = "en"

const args = process.argv.slice(2)
const dryRun = args.includes("--dry-run")
function getArg(flag) {
	const idx = args.indexOf(flag)
	if (idx === -1 || idx === args.length - 1) return null
	return args[idx + 1]
}
const targetLanguagesArg = getArg("--languages")
const targetLanguages = targetLanguagesArg ? targetLanguagesArg.split(",").filter(Boolean) : null

/**
 * Recursively merge `src` into `tgt`:
 * - For each key in src, if missing in tgt → copy from src
 * - For each nested object in src, recurse into matching tgt key
 * - For each key in tgt that is NOT in src → drop it (clean up stale keys)
 * - Returns the merged object
 */
function mergeKeyTree(src, tgt) {
	const result = {}
	for (const [k, sv] of Object.entries(src)) {
		const tv = tgt?.[k]
		if (sv && typeof sv === "object" && !Array.isArray(sv)) {
			result[k] = mergeKeyTree(sv, typeof tv === "object" && tv !== null ? tv : {})
		} else if (typeof tv === "string") {
			// Preserve existing translation
			result[k] = tv
		} else {
			// Missing in target — fall back to en baseline
			result[k] = sv
		}
	}
	return result
}

function deepEqual(a, b) {
	return JSON.stringify(a) === JSON.stringify(b)
}

async function main() {
	const langs = (await readdir(LOCALES_DIR, { withFileTypes: true }))
		.filter((d) => d.isDirectory() && d.name !== SOURCE_LANG)
		.map((d) => d.name)
	const targetLangs = targetLanguages || langs

	const namespaces = (await readdir(path.join(LOCALES_DIR, SOURCE_LANG)))
		.filter((f) => f.endsWith(".json"))
		.map((f) => f.replace(/\.json$/, ""))

	let changed = 0
	let unchanged = 0

	for (const lang of targetLangs) {
		for (const ns of namespaces) {
			const enPath = path.join(LOCALES_DIR, SOURCE_LANG, `${ns}.json`)
			const tgtPath = path.join(LOCALES_DIR, lang, `${ns}.json`)

			const enJson = JSON.parse(await readFile(enPath, "utf-8"))
			let tgtJson = {}
			try {
				tgtJson = JSON.parse(await readFile(tgtPath, "utf-8"))
			} catch {
				// Missing — start from empty
			}

			const merged = mergeKeyTree(enJson, tgtJson)
			if (deepEqual(merged, tgtJson)) {
				unchanged++
				continue
			}

			changed++
			if (!dryRun) {
				await writeFile(tgtPath, `${JSON.stringify(merged, null, "\t")}\n`, "utf-8")
			}
			console.log(`  ${dryRun ? "[would update]" : "[updated]"} ${lang}/${ns}.json`)
		}
	}

	console.log()
	console.log(`Done. changed=${changed} unchanged=${unchanged} dryRun=${dryRun}`)
}

main().catch((err) => {
	console.error(err)
	process.exit(1)
})
