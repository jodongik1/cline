import { TelemetrySettingEnum, TelemetrySettingRequest } from "@shared/proto/cline/state"
import { useCallback } from "react"
import { useTranslation } from "react-i18next"
import { useExtensionState } from "@/context/ExtensionStateContext"
import { StateServiceClient } from "@/services/grpc-client"

const telemetryRequest = TelemetrySettingRequest.create({
	setting: TelemetrySettingEnum.ENABLED,
})

export const TelemetryBanner: React.FC = () => {
	const { navigateToSettings } = useExtensionState()
	const { t } = useTranslation("common")

	const handleClose = useCallback(() => {
		StateServiceClient.updateTelemetrySetting(telemetryRequest).catch(console.error)
	}, [])

	const handleOpenSettings = useCallback(() => {
		handleClose()
		navigateToSettings()
	}, [handleClose, navigateToSettings])

	return (
		<div className="bg-banner-background text-banner-foreground px-3 py-2 flex flex-col gap-1 shrink-0 mb-1 relative text-sm m-4">
			<h3 className="m-0">{t("telemetryBanner.heading")}</h3>
			<i>{t("telemetryBanner.experimentalAccess")}</i>
			<p className="m-0">{t("telemetryBanner.description")}</p>
			<p className="m-0">
				<span>{t("telemetryBanner.settingsPrefix")}</span>
				<span className="text-link cursor-pointer" onClick={handleOpenSettings}>
					{t("telemetryBanner.settingsLink")}
				</span>
				{t("telemetryBanner.settingsSuffix")}
			</p>

			{/* Close button */}
			<button
				aria-label={t("telemetryBanner.closeAriaLabel")}
				className="absolute top-3 right-3 opacity-70 hover:opacity-100 cursor-pointer border-0 bg-transparent p-0 text-inherit"
				onClick={handleClose}
				type="button">
				✕
			</button>
		</div>
	)
}

export default TelemetryBanner
