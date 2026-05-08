import { useMemo } from "react"
import { useTranslation } from "react-i18next"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"

interface CheckpointErrorProps {
	checkpointManagerErrorMessage?: string
	handleCheckpointSettingsClick: () => void
}

// Backend-emitted signal strings. We detect by matching the English signal,
// but display a translated equivalent. If none match, the raw backend message
// is shown as a fallback.
const ERROR_SIGNALS = [
	{
		match: (msg: string) => msg.includes("Git must be installed to use checkpoints."),
		key: "taskHeader.checkpoint.errors.gitNotInstalled",
		showGitInstructions: true,
		showDisableButton: false,
	},
	{
		match: (msg: string) => msg.includes("multi-root workspaces"),
		key: "taskHeader.checkpoint.errors.multiRootNotSupported",
		showGitInstructions: false,
		showDisableButton: true,
	},
	{
		match: (msg: string) => msg.startsWith("Checkpoints are taking longer than expected"),
		key: "taskHeader.checkpoint.errors.timeoutLong",
		showGitInstructions: false,
		showDisableButton: true,
	},
	{
		match: (msg: string) => msg.startsWith("Checkpoints initialization timed out"),
		key: "taskHeader.checkpoint.errors.timedOut",
		showGitInstructions: false,
		showDisableButton: true,
	},
	{
		match: (msg: string) => msg.startsWith("Checkpoints taking too long to initialize"),
		key: "taskHeader.checkpoint.errors.timeoutShort",
		showGitInstructions: false,
		showDisableButton: true,
	},
] as const

export const CheckpointError: React.FC<CheckpointErrorProps> = ({
	checkpointManagerErrorMessage,
	handleCheckpointSettingsClick,
}) => {
	const { t } = useTranslation("chat")
	const messages = useMemo(() => {
		if (!checkpointManagerErrorMessage) {
			return { message: undefined, showDisableButton: false, showGitInstructions: false }
		}
		const matched = ERROR_SIGNALS.find((s) => s.match(checkpointManagerErrorMessage))
		if (matched) {
			return {
				message: t(matched.key),
				showDisableButton: matched.showDisableButton,
				showGitInstructions: matched.showGitInstructions,
			}
		}
		// Fallback: keep the legacy disabling-checkpoints suffix stripping behavior
		const fallback = checkpointManagerErrorMessage.replace(/disabling checkpoints\.$/, "")
		const showDisableButton = checkpointManagerErrorMessage.endsWith("disabling checkpoints.")
		return { message: fallback, showDisableButton, showGitInstructions: false }
	}, [checkpointManagerErrorMessage, t])

	if (!checkpointManagerErrorMessage) {
		return null
	}

	return (
		<div className="flex items-center justify-center w-full">
			<Alert title={messages.message} variant="danger">
				<AlertDescription className="flex gap-2 justify-end">
					{messages.showDisableButton && (
						<Button
							aria-label={t("taskHeader.checkpoint.disable")}
							onClick={handleCheckpointSettingsClick}
							variant="ghost">
							{t("taskHeader.checkpoint.disable")}
						</Button>
					)}
					{messages.showGitInstructions && (
						<a
							className="text-link underline"
							href="https://github.com/cline/cline/wiki/Installing-Git-for-Checkpoints">
							{t("taskHeader.checkpoint.seeInstructions")}
						</a>
					)}
				</AlertDescription>
			</Alert>
		</div>
	)
}
