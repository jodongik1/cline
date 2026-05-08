#!/usr/bin/env node
/**
 * Validates that every locale's namespace JSON file has the same key tree as
 * the English source-of-truth, and that interpolation placeholders / Trans
 * tokens are preserved. Used in CI and as a pre-commit check.
 *
 * Usage:
 *   node scripts/i18n-key-diff.mjs           # report all issues
 *   node scripts/i18n-key-diff.mjs --strict  # exit 1 on any issue (CI mode)
 *   node scripts/i18n-key-diff.mjs --json    # machine-readable output
 *
 * Exit codes:
 *   0 — no issues (or non-strict mode)
 *   1 — issues found in --strict mode, or filesystem error
 */

import { readdir, readFile } from "node:fs/promises"
import path from "node:path"
import { fileURLToPath } from "node:url"

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const LOCALES_DIR = path.resolve(__dirname, "../webview-ui/src/i18n/locales")
const SOURCE_LANG = "en"

const args = process.argv.slice(2)
const strict = args.includes("--strict")
const jsonOutput = args.includes("--json")

function leafKeys(obj, prefix = "") {
	const keys = []
	for (const [k, v] of Object.entries(obj || {})) {
		const path = prefix ? `${prefix}.${k}` : k
		if (v && typeof v === "object" && !Array.isArray(v)) {
			keys.push(...leafKeys(v, path))
		} else {
			keys.push(path)
		}
	}
	return keys.sort()
}

function tokenSignature(str) {
	if (typeof str !== "string") return { interp: [], trans: [] }
	const interp = (str.match(/\{\{[^}]+\}\}/g) || []).sort()
	const trans = (str.match(/<\d+>/g) || []).sort()
	return { interp, trans }
}

function getNested(obj, dotPath) {
	return dotPath.split(".").reduce((acc, k) => (acc && typeof acc === "object" ? acc[k] : undefined), obj)
}

function compareTokens(srcVal, tgtVal, key) {
	if (typeof srcVal !== "string") return []
	const sSig = tokenSignature(srcVal)
	const tSig = tokenSignature(typeof tgtVal === "string" ? tgtVal : "")
	const issues = []

	if (sSig.interp.length !== tSig.interp.length) {
		issues.push({ key, type: "interp_count", en: sSig.interp.length, target: tSig.interp.length })
	} else {
		for (let i = 0; i < sSig.interp.length; i++) {
			if (sSig.interp[i] !== tSig.interp[i]) {
				issues.push({ key, type: "interp_name", en: sSig.interp[i], target: tSig.interp[i] })
				break
			}
		}
	}

	if (sSig.trans.length !== tSig.trans.length) {
		issues.push({ key, type: "trans_count", en: sSig.trans.length, target: tSig.trans.length })
	}

	return issues
}

async function loadJson(filePath) {
	try {
		const raw = await readFile(filePath, "utf-8")
		return JSON.parse(raw)
	} catch (err) {
		throw new Error(`Failed to read/parse ${filePath}: ${err.message}`)
	}
}

async function main() {
	const langs = (await readdir(LOCALES_DIR, { withFileTypes: true })).filter((d) => d.isDirectory()).map((d) => d.name)
	if (!langs.includes(SOURCE_LANG)) {
		console.error(`ERROR: source language '${SOURCE_LANG}' not found in ${LOCALES_DIR}`)
		process.exit(1)
	}

	const namespaces = (await readdir(path.join(LOCALES_DIR, SOURCE_LANG)))
		.filter((f) => f.endsWith(".json"))
		.map((f) => f.replace(/\.json$/, ""))

	const report = {} // { lang: { ns: { missing: [], extra: [], tokenIssues: [] } } }
	let totalMissing = 0
	let totalExtra = 0
	let totalTokenIssues = 0

	for (const ns of namespaces) {
		const srcPath = path.join(LOCALES_DIR, SOURCE_LANG, `${ns}.json`)
		const srcJson = await loadJson(srcPath)
		const srcLeaves = leafKeys(srcJson)
		const srcLeafSet = new Set(srcLeaves)

		for (const lang of langs) {
			if (lang === SOURCE_LANG) continue
			const tgtPath = path.join(LOCALES_DIR, lang, `${ns}.json`)
			let tgtJson
			try {
				tgtJson = await loadJson(tgtPath)
			} catch (err) {
				report[lang] = report[lang] || {}
				report[lang][ns] = { missing: srcLeaves, extra: [], tokenIssues: [], error: err.message }
				totalMissing += srcLeaves.length
				continue
			}

			const tgtLeaves = leafKeys(tgtJson)
			const tgtLeafSet = new Set(tgtLeaves)
			const missing = srcLeaves.filter((k) => !tgtLeafSet.has(k))
			const extra = tgtLeaves.filter((k) => !srcLeafSet.has(k))
			const tokenIssues = []
			for (const key of srcLeaves) {
				if (tgtLeafSet.has(key)) {
					tokenIssues.push(...compareTokens(getNested(srcJson, key), getNested(tgtJson, key), key))
				}
			}

			if (missing.length > 0 || extra.length > 0 || tokenIssues.length > 0) {
				report[lang] = report[lang] || {}
				report[lang][ns] = { missing, extra, tokenIssues }
				totalMissing += missing.length
				totalExtra += extra.length
				totalTokenIssues += tokenIssues.length
			}
		}
	}

	if (jsonOutput) {
		console.log(JSON.stringify({ summary: { totalMissing, totalExtra, totalTokenIssues }, report }, null, 2))
	} else {
		console.log(`i18n key diff vs ${SOURCE_LANG}/`)
		console.log(`  languages checked: ${langs.length - 1}`)
		console.log(`  namespaces: ${namespaces.length}`)
		console.log(`  missing keys: ${totalMissing}`)
		console.log(`  extra keys: ${totalExtra}`)
		console.log(`  token issues: ${totalTokenIssues}`)
		console.log()

		const langsWithIssues = Object.keys(report).sort()
		if (langsWithIssues.length === 0) {
			console.log("✓ All locales match en/ exactly.")
		} else {
			for (const lang of langsWithIssues) {
				console.log(`[${lang}]`)
				for (const [ns, issues] of Object.entries(report[lang])) {
					if (issues.error) {
						console.log(`  ${ns}.json — ERROR: ${issues.error}`)
						continue
					}
					if (issues.missing.length > 0) {
						console.log(`  ${ns}.json — missing ${issues.missing.length} key(s):`)
						issues.missing.slice(0, 10).forEach((k) => {
							console.log(`    - ${k}`)
						})
						if (issues.missing.length > 10) console.log(`    ...and ${issues.missing.length - 10} more`)
					}
					if (issues.extra.length > 0) {
						console.log(`  ${ns}.json — ${issues.extra.length} extra key(s):`)
						issues.extra.slice(0, 5).forEach((k) => {
							console.log(`    + ${k}`)
						})
					}
					if (issues.tokenIssues.length > 0) {
						console.log(`  ${ns}.json — ${issues.tokenIssues.length} token issue(s):`)
						issues.tokenIssues.slice(0, 5).forEach((iss) => {
							console.log(`    ! ${iss.key}: ${iss.type} (en=${iss.en}, target=${iss.target})`)
						})
					}
				}
				console.log()
			}
		}
	}

	if (strict && (totalMissing > 0 || totalExtra > 0 || totalTokenIssues > 0)) {
		process.exit(1)
	}
}

main().catch((err) => {
	console.error(err)
	process.exit(1)
})
