import { type ReactNode, useEffect } from "react"
import { I18nextProvider } from "react-i18next"
import { useExtensionState } from "@/context/ExtensionStateContext"
import i18n, { resolveLocale } from "./index"

export function I18nProvider({ children }: { children: ReactNode }) {
	const { preferredLanguage } = useExtensionState()

	useEffect(() => {
		const locale = resolveLocale(preferredLanguage)
		if (i18n.language !== locale) {
			i18n.changeLanguage(locale)
		}
	}, [preferredLanguage])

	return <I18nextProvider i18n={i18n}>{children}</I18nextProvider>
}
