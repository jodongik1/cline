import "react-i18next"
import type account from "./locales/en/account.json"
import type browser from "./locales/en/browser.json"
import type chat from "./locales/en/chat.json"
import type clineRules from "./locales/en/clineRules.json"
import type common from "./locales/en/common.json"
import type history from "./locales/en/history.json"
import type mcp from "./locales/en/mcp.json"
import type menu from "./locales/en/menu.json"
import type onboarding from "./locales/en/onboarding.json"
import type settings from "./locales/en/settings.json"
import type welcome from "./locales/en/welcome.json"
import type worktrees from "./locales/en/worktrees.json"

declare module "react-i18next" {
	interface CustomTypeOptions {
		defaultNS: "common"
		resources: {
			common: typeof common
			settings: typeof settings
			chat: typeof chat
			mcp: typeof mcp
			account: typeof account
			history: typeof history
			clineRules: typeof clineRules
			worktrees: typeof worktrees
			welcome: typeof welcome
			onboarding: typeof onboarding
			menu: typeof menu
			browser: typeof browser
		}
	}
}
