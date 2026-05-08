import { VSCodeLink } from "@vscode/webview-ui-toolkit/react"
import { useTranslation } from "react-i18next"
import Section from "../Section"

interface AboutSectionProps {
	version: string
	renderSectionHeader: (tabId: string) => JSX.Element | null
}
const AboutSection = ({ version, renderSectionHeader }: AboutSectionProps) => {
	const { t } = useTranslation("settings")
	return (
		<div>
			{renderSectionHeader("about")}
			<Section>
				<div className="flex px-4 flex-col gap-2">
					<h2 className="text-lg font-semibold">{t("about.version", { version })}</h2>
					<p>{t("about.intro")}</p>

					<h3 className="text-md font-semibold">{t("about.communityHeader")}</h3>
					<p>
						<VSCodeLink href="https://x.com/cline">{t("about.links.x")}</VSCodeLink>
						{" • "}
						<VSCodeLink href="https://discord.gg/cline">{t("about.links.discord")}</VSCodeLink>
						{" • "}
						<VSCodeLink href="https://www.reddit.com/r/cline/"> {t("about.links.reddit")}</VSCodeLink>
					</p>

					<h3 className="text-md font-semibold">{t("about.developmentHeader")}</h3>
					<p>
						<VSCodeLink href="https://github.com/cline/cline">{t("about.links.github")}</VSCodeLink>
						{" • "}
						<VSCodeLink href="https://github.com/cline/cline/issues"> {t("about.links.issues")}</VSCodeLink>
						{" • "}
						<VSCodeLink href="https://github.com/cline/cline/discussions/categories/feature-requests?discussions_q=is%3Aopen+category%3A%22Feature+Requests%22+sort%3Atop">
							{" "}
							{t("about.links.featureRequests")}
						</VSCodeLink>
					</p>

					<h3 className="text-md font-semibold">{t("about.resourcesHeader")}</h3>
					<p>
						<VSCodeLink href="https://docs.cline.bot/">{t("about.links.docs")}</VSCodeLink>
						{" • "}
						<VSCodeLink href="https://cline.bot/">{t("about.links.home")}</VSCodeLink>
					</p>
				</div>
			</Section>
		</div>
	)
}

export default AboutSection
