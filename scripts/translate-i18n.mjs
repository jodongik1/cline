#!/usr/bin/env node
/**
 * One-shot translation script for webview-ui i18n locales.
 *
 * Reads `webview-ui/src/i18n/locales/en/<ns>.json` as source of truth and translates
 * each namespace into the 17 target languages using the Claude API. Preserves
 * `{{var}}` placeholders, `<1>...</1>` Trans tokens, JSON structure, and the brand
 * name glossary.
 *
 * Usage:
 *   ANTHROPIC_API_KEY=sk-... node scripts/translate-i18n.mjs
 *   ANTHROPIC_API_KEY=sk-... node scripts/translate-i18n.mjs --languages ko,ja
 *   ANTHROPIC_API_KEY=sk-... node scripts/translate-i18n.mjs --namespaces chat,common
 *   ANTHROPIC_API_KEY=sk-... node scripts/translate-i18n.mjs --force  # overwrite even if not empty
 *
 * Notes:
 *   - This script is intentionally NOT committed for routine work; it's a one-shot tool.
 *   - Add to .gitignore if you don't want it tracked.
 *   - Validates output JSON structure and placeholder counts before writing.
 *   - On validation failure, retries once; on second failure, leaves the file unchanged
 *     and logs the language/namespace that needs manual attention.
 */

import { readFile, writeFile } from "node:fs/promises"
import path from "node:path"
import { fileURLToPath } from "node:url"

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const LOCALES_DIR = path.resolve(__dirname, "../webview-ui/src/i18n/locales")

const ALL_LANGUAGES = {
	ko: "Korean",
	ja: "Japanese",
	"zh-CN": "Simplified Chinese",
	"zh-TW": "Traditional Chinese",
	es: "Spanish",
	fr: "French",
	de: "German",
	it: "Italian",
	"pt-BR": "Brazilian Portuguese",
	"pt-PT": "European Portuguese",
	ru: "Russian",
	ar: "Arabic",
	hi: "Hindi",
	hu: "Hungarian",
	cs: "Czech",
	pl: "Polish",
	tr: "Turkish",
}

const ALL_NAMESPACES = [
	"common",
	"settings",
	"chat",
	"mcp",
	"account",
	"history",
	"clineRules",
	"worktrees",
	"welcome",
	"onboarding",
	"menu",
	"browser",
]

// CLI args
const args = process.argv.slice(2)
function getArg(flag, fallback) {
	const idx = args.indexOf(flag)
	if (idx === -1 || idx === args.length - 1) return fallback
	return args[idx + 1]
}
const force = args.includes("--force")
const targetLanguages = (getArg("--languages") || "").split(",").filter(Boolean)
const targetNamespaces = (getArg("--namespaces") || "").split(",").filter(Boolean)
const model = getArg("--model", "claude-sonnet-4-6")

const languages = targetLanguages.length ? targetLanguages : Object.keys(ALL_LANGUAGES)
const namespaces = targetNamespaces.length ? targetNamespaces : ALL_NAMESPACES

const apiKey = process.env.ANTHROPIC_API_KEY
if (!apiKey) {
	console.error("ERROR: ANTHROPIC_API_KEY environment variable is required.")
	process.exit(1)
}

// Glossary — terms NOT to translate. Brand names, product names, technical tokens.
const NO_TRANSLATE = [
	"Cline",
	"MCP",
	"GitHub",
	"VSCode",
	"X",
	"Discord",
	"Reddit",
	"LinkedIn",
	"YOLO",
	"Plan",
	"Act",
	"OAuth",
	"OpenRouter",
	"OpenAI",
	"Anthropic",
	"Claude",
	"GPT",
	"Codex",
	"Gemini",
	"Sonnet",
	"Tailwind",
	"Next.js",
	".clinerules",
	".clineignore",
	".worktreeinclude",
	".gitignore",
	"PowerShell",
]

const SYSTEM_PROMPT = (lang) => `You are a professional translator producing UI strings for a coding assistant called Cline.

Translate the JSON values from English to ${lang}. Output ONLY a valid JSON object with the exact same key structure.

CRITICAL RULES:
1. Preserve key names EXACTLY — do not translate or modify keys.
2. Preserve all interpolation placeholders like {{var}}, {{count}}, {{name}} — never translate these.
3. Preserve all Trans component tokens like <1>...</1>, <3>...</3>, <code>...</code> — translate the content INSIDE the tags but never modify the tag numbers/names.
4. Do NOT translate brand/technical terms: ${NO_TRANSLATE.join(", ")}.
5. Preserve backslashes (\\n, \\t, \\") as-is.
6. Preserve emoji and codicon classes (codicon-*).
7. Preserve file extensions (.md, .txt, .json, .clinerules) and CLI flag patterns.
8. Preserve numbers and units (e.g., "7500px", "5 minutes", "1.5x").
9. For UI labels, use the natural concise tone of the target language. Do not over-elaborate.
10. Output ONLY the JSON object, no markdown fences, no commentary.`

async function callClaude(systemPrompt, userContent) {
	const response = await fetch("https://api.anthropic.com/v1/messages", {
		method: "POST",
		headers: {
			"Content-Type": "application/json",
			"x-api-key": apiKey,
			"anthropic-version": "2023-06-01",
		},
		body: JSON.stringify({
			model,
			max_tokens: 8192,
			system: systemPrompt,
			messages: [{ role: "user", content: userContent }],
		}),
	})

	if (!response.ok) {
		const text = await response.text()
		throw new Error(`Claude API error ${response.status}: ${text}`)
	}

	const json = await response.json()
	return json.content?.[0]?.text || ""
}

// Recursively collect leaf keys (dot-paths) from an object.
function leafKeys(obj, prefix = "") {
	const keys = []
	for (const [k, v] of Object.entries(obj)) {
		const path = prefix ? `${prefix}.${k}` : k
		if (v && typeof v === "object" && !Array.isArray(v)) {
			keys.push(...leafKeys(v, path))
		} else {
			keys.push(path)
		}
	}
	return keys.sort()
}

// Count {{var}} placeholders and <1>...</1> Trans tokens.
function tokenSignature(str) {
	if (typeof str !== "string") return { interp: 0, trans: 0 }
	const interp = (str.match(/\{\{[^}]+\}\}/g) || []).length
	const trans = (str.match(/<\d+>/g) || []).length
	return { interp, trans }
}

function compareSignatures(srcObj, tgtObj, prefix = "") {
	const issues = []
	for (const [k, v] of Object.entries(srcObj)) {
		const path = prefix ? `${prefix}.${k}` : k
		const tv = tgtObj?.[k]
		if (v && typeof v === "object" && !Array.isArray(v)) {
			if (!tv || typeof tv !== "object") {
				issues.push(`${path}: missing nested object`)
				continue
			}
			issues.push(...compareSignatures(v, tv, path))
		} else if (typeof v === "string") {
			const sSig = tokenSignature(v)
			const tSig = tokenSignature(typeof tv === "string" ? tv : "")
			if (sSig.interp !== tSig.interp) {
				issues.push(`${path}: interpolation count mismatch (en=${sSig.interp}, target=${tSig.interp})`)
			}
			if (sSig.trans !== tSig.trans) {
				issues.push(`${path}: Trans token count mismatch (en=${sSig.trans}, target=${tSig.trans})`)
			}
		}
	}
	return issues
}

async function translateOne(ns, lang) {
	const langName = ALL_LANGUAGES[lang]
	if (!langName) throw new Error(`Unknown language: ${lang}`)

	const enPath = path.join(LOCALES_DIR, "en", `${ns}.json`)
	const tgtPath = path.join(LOCALES_DIR, lang, `${ns}.json`)

	const enRaw = await readFile(enPath, "utf-8")
	const enJson = JSON.parse(enRaw)

	// Skip if target already has full content (unless --force)
	if (!force) {
		try {
			const existingRaw = await readFile(tgtPath, "utf-8")
			const existingJson = JSON.parse(existingRaw)
			if (Object.keys(existingJson).length > 0) {
				const enLeaves = leafKeys(enJson)
				const tgtLeaves = leafKeys(existingJson)
				const missing = enLeaves.filter((k) => !tgtLeaves.includes(k))
				if (missing.length === 0) {
					console.log(`  [skip] ${lang}/${ns}.json already complete`)
					return { status: "skipped" }
				}
			}
		} catch {
			// File missing or unreadable — proceed to translate
		}
	}

	console.log(`  [translate] ${lang}/${ns}.json`)
	const userContent = `Translate this JSON to ${langName}:\n\n${enRaw}`

	for (let attempt = 1; attempt <= 2; attempt++) {
		try {
			const raw = await callClaude(SYSTEM_PROMPT(langName), userContent)
			// Strip optional markdown fences
			const stripped = raw.replace(/^```(?:json)?\s*/i, "").replace(/\s*```\s*$/i, "")
			const parsed = JSON.parse(stripped)

			// Validate key structure
			const enLeaves = leafKeys(enJson)
			const tgtLeaves = leafKeys(parsed)
			const missingKeys = enLeaves.filter((k) => !tgtLeaves.includes(k))
			const extraKeys = tgtLeaves.filter((k) => !enLeaves.includes(k))
			if (missingKeys.length > 0 || extraKeys.length > 0) {
				throw new Error(
					`Key mismatch — missing: [${missingKeys.slice(0, 5).join(", ")}], extra: [${extraKeys.slice(0, 5).join(", ")}]`,
				)
			}

			// Validate placeholder/Trans token preservation
			const sigIssues = compareSignatures(enJson, parsed)
			if (sigIssues.length > 0) {
				throw new Error(`Signature issues: ${sigIssues.slice(0, 3).join("; ")}`)
			}

			// Pretty-print with tabs (matches existing style)
			await writeFile(tgtPath, `${JSON.stringify(parsed, null, "\t")}\n`, "utf-8")
			return { status: "ok" }
		} catch (err) {
			if (attempt === 2) {
				console.error(`    ✗ ${lang}/${ns}.json failed twice: ${err.message}`)
				return { status: "failed", error: err.message }
			}
			console.warn(`    ⚠ attempt ${attempt} failed: ${err.message} — retrying...`)
		}
	}
	return { status: "failed" }
}

async function main() {
	console.log(
		`Translating ${namespaces.length} namespaces × ${languages.length} languages = ${namespaces.length * languages.length} files`,
	)
	console.log(`Model: ${model}`)
	console.log(`Force overwrite: ${force}`)
	console.log()

	const results = { ok: 0, skipped: 0, failed: [] }
	for (const lang of languages) {
		console.log(`[${lang}] ${ALL_LANGUAGES[lang]}`)
		for (const ns of namespaces) {
			const r = await translateOne(ns, lang)
			if (r.status === "ok") results.ok++
			else if (r.status === "skipped") results.skipped++
			else results.failed.push(`${lang}/${ns}: ${r.error || "unknown"}`)
		}
	}

	console.log()
	console.log(`Done. ok=${results.ok} skipped=${results.skipped} failed=${results.failed.length}`)
	if (results.failed.length > 0) {
		console.log("Failed files (need manual attention):")
		results.failed.forEach((f) => {
			console.log(`  - ${f}`)
		})
		process.exit(1)
	}
}

main().catch((err) => {
	console.error(err)
	process.exit(1)
})
