import { VSCodeButton, VSCodeLink } from "@vscode/webview-ui-toolkit/react"
import { useTranslation } from "react-i18next"
import { useClineSignIn } from "@/context/ClineAuthContext"
import { useExtensionState } from "@/context/ExtensionStateContext"
import ClineLogoVariable from "../../assets/ClineLogoVariable"

export const AccountWelcomeView = () => {
	const { t } = useTranslation("account")
	const { environment } = useExtensionState()
	const { isLoginLoading, handleSignIn } = useClineSignIn()

	return (
		<div className="flex flex-col items-center gap-2.5">
			<ClineLogoVariable className="size-16 mb-4" environment={environment} />

			<p>{t("signupCta.description")}</p>

			<VSCodeButton className="w-full mb-4" disabled={isLoginLoading} onClick={handleSignIn}>
				{t("signupCta.signUp")}
				{isLoginLoading && (
					<span className="ml-1 animate-spin">
						<span className="codicon codicon-refresh" />
					</span>
				)}
			</VSCodeButton>

			<p className="text-(--vscode-descriptionForeground) text-xs text-center m-0">
				{t("signupCta.agreementPrefix")}
				<VSCodeLink href="https://cline.bot/tos">{t("signupCta.termsOfService")}</VSCodeLink>
				{t("signupCta.agreementMiddle")}
				<VSCodeLink href="https://cline.bot/privacy">{t("signupCta.privacyPolicy")}</VSCodeLink>
			</p>
		</div>
	)
}
