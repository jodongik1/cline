import { getLanguageKey, type LanguageDisplay, type LanguageKey } from "@shared/Languages"
import i18n from "i18next"
import { initReactI18next } from "react-i18next"

import arAccount from "./locales/ar/account.json"
import arBrowser from "./locales/ar/browser.json"
import arChat from "./locales/ar/chat.json"
import arClineRules from "./locales/ar/clineRules.json"
import arCommon from "./locales/ar/common.json"
import arHistory from "./locales/ar/history.json"
import arMcp from "./locales/ar/mcp.json"
import arMenu from "./locales/ar/menu.json"
import arOnboarding from "./locales/ar/onboarding.json"
import arSettings from "./locales/ar/settings.json"
import arWelcome from "./locales/ar/welcome.json"
import arWorktrees from "./locales/ar/worktrees.json"
import csAccount from "./locales/cs/account.json"
import csBrowser from "./locales/cs/browser.json"
import csChat from "./locales/cs/chat.json"
import csClineRules from "./locales/cs/clineRules.json"
import csCommon from "./locales/cs/common.json"
import csHistory from "./locales/cs/history.json"
import csMcp from "./locales/cs/mcp.json"
import csMenu from "./locales/cs/menu.json"
import csOnboarding from "./locales/cs/onboarding.json"
import csSettings from "./locales/cs/settings.json"
import csWelcome from "./locales/cs/welcome.json"
import csWorktrees from "./locales/cs/worktrees.json"
import deAccount from "./locales/de/account.json"
import deBrowser from "./locales/de/browser.json"
import deChat from "./locales/de/chat.json"
import deClineRules from "./locales/de/clineRules.json"
import deCommon from "./locales/de/common.json"
import deHistory from "./locales/de/history.json"
import deMcp from "./locales/de/mcp.json"
import deMenu from "./locales/de/menu.json"
import deOnboarding from "./locales/de/onboarding.json"
import deSettings from "./locales/de/settings.json"
import deWelcome from "./locales/de/welcome.json"
import deWorktrees from "./locales/de/worktrees.json"
import enAccount from "./locales/en/account.json"
import enBrowser from "./locales/en/browser.json"
import enChat from "./locales/en/chat.json"
import enClineRules from "./locales/en/clineRules.json"
import enCommon from "./locales/en/common.json"
import enHistory from "./locales/en/history.json"
import enMcp from "./locales/en/mcp.json"
import enMenu from "./locales/en/menu.json"
import enOnboarding from "./locales/en/onboarding.json"
import enSettings from "./locales/en/settings.json"
import enWelcome from "./locales/en/welcome.json"
import enWorktrees from "./locales/en/worktrees.json"
import esAccount from "./locales/es/account.json"
import esBrowser from "./locales/es/browser.json"
import esChat from "./locales/es/chat.json"
import esClineRules from "./locales/es/clineRules.json"
import esCommon from "./locales/es/common.json"
import esHistory from "./locales/es/history.json"
import esMcp from "./locales/es/mcp.json"
import esMenu from "./locales/es/menu.json"
import esOnboarding from "./locales/es/onboarding.json"
import esSettings from "./locales/es/settings.json"
import esWelcome from "./locales/es/welcome.json"
import esWorktrees from "./locales/es/worktrees.json"
import frAccount from "./locales/fr/account.json"
import frBrowser from "./locales/fr/browser.json"
import frChat from "./locales/fr/chat.json"
import frClineRules from "./locales/fr/clineRules.json"
import frCommon from "./locales/fr/common.json"
import frHistory from "./locales/fr/history.json"
import frMcp from "./locales/fr/mcp.json"
import frMenu from "./locales/fr/menu.json"
import frOnboarding from "./locales/fr/onboarding.json"
import frSettings from "./locales/fr/settings.json"
import frWelcome from "./locales/fr/welcome.json"
import frWorktrees from "./locales/fr/worktrees.json"
import hiAccount from "./locales/hi/account.json"
import hiBrowser from "./locales/hi/browser.json"
import hiChat from "./locales/hi/chat.json"
import hiClineRules from "./locales/hi/clineRules.json"
import hiCommon from "./locales/hi/common.json"
import hiHistory from "./locales/hi/history.json"
import hiMcp from "./locales/hi/mcp.json"
import hiMenu from "./locales/hi/menu.json"
import hiOnboarding from "./locales/hi/onboarding.json"
import hiSettings from "./locales/hi/settings.json"
import hiWelcome from "./locales/hi/welcome.json"
import hiWorktrees from "./locales/hi/worktrees.json"
import huAccount from "./locales/hu/account.json"
import huBrowser from "./locales/hu/browser.json"
import huChat from "./locales/hu/chat.json"
import huClineRules from "./locales/hu/clineRules.json"
import huCommon from "./locales/hu/common.json"
import huHistory from "./locales/hu/history.json"
import huMcp from "./locales/hu/mcp.json"
import huMenu from "./locales/hu/menu.json"
import huOnboarding from "./locales/hu/onboarding.json"
import huSettings from "./locales/hu/settings.json"
import huWelcome from "./locales/hu/welcome.json"
import huWorktrees from "./locales/hu/worktrees.json"
import itAccount from "./locales/it/account.json"
import itBrowser from "./locales/it/browser.json"
import itChat from "./locales/it/chat.json"
import itClineRules from "./locales/it/clineRules.json"
import itCommon from "./locales/it/common.json"
import itHistory from "./locales/it/history.json"
import itMcp from "./locales/it/mcp.json"
import itMenu from "./locales/it/menu.json"
import itOnboarding from "./locales/it/onboarding.json"
import itSettings from "./locales/it/settings.json"
import itWelcome from "./locales/it/welcome.json"
import itWorktrees from "./locales/it/worktrees.json"
import jaAccount from "./locales/ja/account.json"
import jaBrowser from "./locales/ja/browser.json"
import jaChat from "./locales/ja/chat.json"
import jaClineRules from "./locales/ja/clineRules.json"
import jaCommon from "./locales/ja/common.json"
import jaHistory from "./locales/ja/history.json"
import jaMcp from "./locales/ja/mcp.json"
import jaMenu from "./locales/ja/menu.json"
import jaOnboarding from "./locales/ja/onboarding.json"
import jaSettings from "./locales/ja/settings.json"
import jaWelcome from "./locales/ja/welcome.json"
import jaWorktrees from "./locales/ja/worktrees.json"
import koAccount from "./locales/ko/account.json"
import koBrowser from "./locales/ko/browser.json"
import koChat from "./locales/ko/chat.json"
import koClineRules from "./locales/ko/clineRules.json"
import koCommon from "./locales/ko/common.json"
import koHistory from "./locales/ko/history.json"
import koMcp from "./locales/ko/mcp.json"
import koMenu from "./locales/ko/menu.json"
import koOnboarding from "./locales/ko/onboarding.json"
import koSettings from "./locales/ko/settings.json"
import koWelcome from "./locales/ko/welcome.json"
import koWorktrees from "./locales/ko/worktrees.json"
import plAccount from "./locales/pl/account.json"
import plBrowser from "./locales/pl/browser.json"
import plChat from "./locales/pl/chat.json"
import plClineRules from "./locales/pl/clineRules.json"
import plCommon from "./locales/pl/common.json"
import plHistory from "./locales/pl/history.json"
import plMcp from "./locales/pl/mcp.json"
import plMenu from "./locales/pl/menu.json"
import plOnboarding from "./locales/pl/onboarding.json"
import plSettings from "./locales/pl/settings.json"
import plWelcome from "./locales/pl/welcome.json"
import plWorktrees from "./locales/pl/worktrees.json"
import ptBrAccount from "./locales/pt-BR/account.json"
import ptBrBrowser from "./locales/pt-BR/browser.json"
import ptBrChat from "./locales/pt-BR/chat.json"
import ptBrClineRules from "./locales/pt-BR/clineRules.json"
import ptBrCommon from "./locales/pt-BR/common.json"
import ptBrHistory from "./locales/pt-BR/history.json"
import ptBrMcp from "./locales/pt-BR/mcp.json"
import ptBrMenu from "./locales/pt-BR/menu.json"
import ptBrOnboarding from "./locales/pt-BR/onboarding.json"
import ptBrSettings from "./locales/pt-BR/settings.json"
import ptBrWelcome from "./locales/pt-BR/welcome.json"
import ptBrWorktrees from "./locales/pt-BR/worktrees.json"
import ptPtAccount from "./locales/pt-PT/account.json"
import ptPtBrowser from "./locales/pt-PT/browser.json"
import ptPtChat from "./locales/pt-PT/chat.json"
import ptPtClineRules from "./locales/pt-PT/clineRules.json"
import ptPtCommon from "./locales/pt-PT/common.json"
import ptPtHistory from "./locales/pt-PT/history.json"
import ptPtMcp from "./locales/pt-PT/mcp.json"
import ptPtMenu from "./locales/pt-PT/menu.json"
import ptPtOnboarding from "./locales/pt-PT/onboarding.json"
import ptPtSettings from "./locales/pt-PT/settings.json"
import ptPtWelcome from "./locales/pt-PT/welcome.json"
import ptPtWorktrees from "./locales/pt-PT/worktrees.json"
import ruAccount from "./locales/ru/account.json"
import ruBrowser from "./locales/ru/browser.json"
import ruChat from "./locales/ru/chat.json"
import ruClineRules from "./locales/ru/clineRules.json"
import ruCommon from "./locales/ru/common.json"
import ruHistory from "./locales/ru/history.json"
import ruMcp from "./locales/ru/mcp.json"
import ruMenu from "./locales/ru/menu.json"
import ruOnboarding from "./locales/ru/onboarding.json"
import ruSettings from "./locales/ru/settings.json"
import ruWelcome from "./locales/ru/welcome.json"
import ruWorktrees from "./locales/ru/worktrees.json"
import trAccount from "./locales/tr/account.json"
import trBrowser from "./locales/tr/browser.json"
import trChat from "./locales/tr/chat.json"
import trClineRules from "./locales/tr/clineRules.json"
import trCommon from "./locales/tr/common.json"
import trHistory from "./locales/tr/history.json"
import trMcp from "./locales/tr/mcp.json"
import trMenu from "./locales/tr/menu.json"
import trOnboarding from "./locales/tr/onboarding.json"
import trSettings from "./locales/tr/settings.json"
import trWelcome from "./locales/tr/welcome.json"
import trWorktrees from "./locales/tr/worktrees.json"
import zhCnAccount from "./locales/zh-CN/account.json"
import zhCnBrowser from "./locales/zh-CN/browser.json"
import zhCnChat from "./locales/zh-CN/chat.json"
import zhCnClineRules from "./locales/zh-CN/clineRules.json"
import zhCnCommon from "./locales/zh-CN/common.json"
import zhCnHistory from "./locales/zh-CN/history.json"
import zhCnMcp from "./locales/zh-CN/mcp.json"
import zhCnMenu from "./locales/zh-CN/menu.json"
import zhCnOnboarding from "./locales/zh-CN/onboarding.json"
import zhCnSettings from "./locales/zh-CN/settings.json"
import zhCnWelcome from "./locales/zh-CN/welcome.json"
import zhCnWorktrees from "./locales/zh-CN/worktrees.json"
import zhTwAccount from "./locales/zh-TW/account.json"
import zhTwBrowser from "./locales/zh-TW/browser.json"
import zhTwChat from "./locales/zh-TW/chat.json"
import zhTwClineRules from "./locales/zh-TW/clineRules.json"
import zhTwCommon from "./locales/zh-TW/common.json"
import zhTwHistory from "./locales/zh-TW/history.json"
import zhTwMcp from "./locales/zh-TW/mcp.json"
import zhTwMenu from "./locales/zh-TW/menu.json"
import zhTwOnboarding from "./locales/zh-TW/onboarding.json"
import zhTwSettings from "./locales/zh-TW/settings.json"
import zhTwWelcome from "./locales/zh-TW/welcome.json"
import zhTwWorktrees from "./locales/zh-TW/worktrees.json"

type NamespaceBundle = {
	common: object
	settings: object
	chat: object
	mcp: object
	account: object
	history: object
	clineRules: object
	worktrees: object
	welcome: object
	onboarding: object
	menu: object
	browser: object
}

const resources: Record<LanguageKey, NamespaceBundle> = {
	en: {
		common: enCommon,
		settings: enSettings,
		chat: enChat,
		mcp: enMcp,
		account: enAccount,
		history: enHistory,
		clineRules: enClineRules,
		worktrees: enWorktrees,
		welcome: enWelcome,
		onboarding: enOnboarding,
		menu: enMenu,
		browser: enBrowser,
	},
	ko: {
		common: koCommon,
		settings: koSettings,
		chat: koChat,
		mcp: koMcp,
		account: koAccount,
		history: koHistory,
		clineRules: koClineRules,
		worktrees: koWorktrees,
		welcome: koWelcome,
		onboarding: koOnboarding,
		menu: koMenu,
		browser: koBrowser,
	},
	ja: {
		common: jaCommon,
		settings: jaSettings,
		chat: jaChat,
		mcp: jaMcp,
		account: jaAccount,
		history: jaHistory,
		clineRules: jaClineRules,
		worktrees: jaWorktrees,
		welcome: jaWelcome,
		onboarding: jaOnboarding,
		menu: jaMenu,
		browser: jaBrowser,
	},
	"zh-CN": {
		common: zhCnCommon,
		settings: zhCnSettings,
		chat: zhCnChat,
		mcp: zhCnMcp,
		account: zhCnAccount,
		history: zhCnHistory,
		clineRules: zhCnClineRules,
		worktrees: zhCnWorktrees,
		welcome: zhCnWelcome,
		onboarding: zhCnOnboarding,
		menu: zhCnMenu,
		browser: zhCnBrowser,
	},
	"zh-TW": {
		common: zhTwCommon,
		settings: zhTwSettings,
		chat: zhTwChat,
		mcp: zhTwMcp,
		account: zhTwAccount,
		history: zhTwHistory,
		clineRules: zhTwClineRules,
		worktrees: zhTwWorktrees,
		welcome: zhTwWelcome,
		onboarding: zhTwOnboarding,
		menu: zhTwMenu,
		browser: zhTwBrowser,
	},
	es: {
		common: esCommon,
		settings: esSettings,
		chat: esChat,
		mcp: esMcp,
		account: esAccount,
		history: esHistory,
		clineRules: esClineRules,
		worktrees: esWorktrees,
		welcome: esWelcome,
		onboarding: esOnboarding,
		menu: esMenu,
		browser: esBrowser,
	},
	fr: {
		common: frCommon,
		settings: frSettings,
		chat: frChat,
		mcp: frMcp,
		account: frAccount,
		history: frHistory,
		clineRules: frClineRules,
		worktrees: frWorktrees,
		welcome: frWelcome,
		onboarding: frOnboarding,
		menu: frMenu,
		browser: frBrowser,
	},
	de: {
		common: deCommon,
		settings: deSettings,
		chat: deChat,
		mcp: deMcp,
		account: deAccount,
		history: deHistory,
		clineRules: deClineRules,
		worktrees: deWorktrees,
		welcome: deWelcome,
		onboarding: deOnboarding,
		menu: deMenu,
		browser: deBrowser,
	},
	it: {
		common: itCommon,
		settings: itSettings,
		chat: itChat,
		mcp: itMcp,
		account: itAccount,
		history: itHistory,
		clineRules: itClineRules,
		worktrees: itWorktrees,
		welcome: itWelcome,
		onboarding: itOnboarding,
		menu: itMenu,
		browser: itBrowser,
	},
	"pt-BR": {
		common: ptBrCommon,
		settings: ptBrSettings,
		chat: ptBrChat,
		mcp: ptBrMcp,
		account: ptBrAccount,
		history: ptBrHistory,
		clineRules: ptBrClineRules,
		worktrees: ptBrWorktrees,
		welcome: ptBrWelcome,
		onboarding: ptBrOnboarding,
		menu: ptBrMenu,
		browser: ptBrBrowser,
	},
	"pt-PT": {
		common: ptPtCommon,
		settings: ptPtSettings,
		chat: ptPtChat,
		mcp: ptPtMcp,
		account: ptPtAccount,
		history: ptPtHistory,
		clineRules: ptPtClineRules,
		worktrees: ptPtWorktrees,
		welcome: ptPtWelcome,
		onboarding: ptPtOnboarding,
		menu: ptPtMenu,
		browser: ptPtBrowser,
	},
	ru: {
		common: ruCommon,
		settings: ruSettings,
		chat: ruChat,
		mcp: ruMcp,
		account: ruAccount,
		history: ruHistory,
		clineRules: ruClineRules,
		worktrees: ruWorktrees,
		welcome: ruWelcome,
		onboarding: ruOnboarding,
		menu: ruMenu,
		browser: ruBrowser,
	},
	ar: {
		common: arCommon,
		settings: arSettings,
		chat: arChat,
		mcp: arMcp,
		account: arAccount,
		history: arHistory,
		clineRules: arClineRules,
		worktrees: arWorktrees,
		welcome: arWelcome,
		onboarding: arOnboarding,
		menu: arMenu,
		browser: arBrowser,
	},
	hi: {
		common: hiCommon,
		settings: hiSettings,
		chat: hiChat,
		mcp: hiMcp,
		account: hiAccount,
		history: hiHistory,
		clineRules: hiClineRules,
		worktrees: hiWorktrees,
		welcome: hiWelcome,
		onboarding: hiOnboarding,
		menu: hiMenu,
		browser: hiBrowser,
	},
	hu: {
		common: huCommon,
		settings: huSettings,
		chat: huChat,
		mcp: huMcp,
		account: huAccount,
		history: huHistory,
		clineRules: huClineRules,
		worktrees: huWorktrees,
		welcome: huWelcome,
		onboarding: huOnboarding,
		menu: huMenu,
		browser: huBrowser,
	},
	cs: {
		common: csCommon,
		settings: csSettings,
		chat: csChat,
		mcp: csMcp,
		account: csAccount,
		history: csHistory,
		clineRules: csClineRules,
		worktrees: csWorktrees,
		welcome: csWelcome,
		onboarding: csOnboarding,
		menu: csMenu,
		browser: csBrowser,
	},
	pl: {
		common: plCommon,
		settings: plSettings,
		chat: plChat,
		mcp: plMcp,
		account: plAccount,
		history: plHistory,
		clineRules: plClineRules,
		worktrees: plWorktrees,
		welcome: plWelcome,
		onboarding: plOnboarding,
		menu: plMenu,
		browser: plBrowser,
	},
	tr: {
		common: trCommon,
		settings: trSettings,
		chat: trChat,
		mcp: trMcp,
		account: trAccount,
		history: trHistory,
		clineRules: trClineRules,
		worktrees: trWorktrees,
		welcome: trWelcome,
		onboarding: trOnboarding,
		menu: trMenu,
		browser: trBrowser,
	},
}

export const resolveLocale = (display: string | undefined): LanguageKey => getLanguageKey(display as LanguageDisplay | undefined)

i18n.use(initReactI18next).init({
	resources,
	lng: "en",
	fallbackLng: "en",
	defaultNS: "common",
	ns: [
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
	],
	interpolation: { escapeValue: false },
	returnNull: false,
})

export default i18n
