import { ActionMetadata } from "./types"

export const ACTION_METADATA: ActionMetadata[] = [
	{
		id: "readFiles",
		labelKey: "autoApprove.actions.readFiles.label",
		shortNameKey: "autoApprove.actions.readFiles.shortName",
		icon: "codicon-search",
		subAction: {
			id: "readFilesExternally",
			labelKey: "autoApprove.actions.readFilesExternally.label",
			shortNameKey: "autoApprove.actions.readFilesExternally.shortName",
			icon: "codicon-folder-opened",
			parentActionId: "readFiles",
		},
	},
	{
		id: "editFiles",
		labelKey: "autoApprove.actions.editFiles.label",
		shortNameKey: "autoApprove.actions.editFiles.shortName",
		icon: "codicon-edit",
		subAction: {
			id: "editFilesExternally",
			labelKey: "autoApprove.actions.editFilesExternally.label",
			shortNameKey: "autoApprove.actions.editFilesExternally.shortName",
			icon: "codicon-files",
			parentActionId: "editFiles",
		},
	},
	{
		id: "executeSafeCommands",
		labelKey: "autoApprove.actions.executeSafeCommands.label",
		shortNameKey: "autoApprove.actions.executeSafeCommands.shortName",
		icon: "codicon-terminal",
		subAction: {
			id: "executeAllCommands",
			labelKey: "autoApprove.actions.executeAllCommands.label",
			shortNameKey: "autoApprove.actions.executeAllCommands.shortName",
			icon: "codicon-terminal-bash",
			parentActionId: "executeSafeCommands",
		},
	},
	{
		id: "useBrowser",
		labelKey: "autoApprove.actions.useBrowser.label",
		shortNameKey: "autoApprove.actions.useBrowser.shortName",
		icon: "codicon-globe",
	},
	{
		id: "useMcp",
		labelKey: "autoApprove.actions.useMcp.label",
		shortNameKey: "autoApprove.actions.useMcp.shortName",
		icon: "codicon-server",
	},
]

export const NOTIFICATIONS_SETTING: ActionMetadata = {
	id: "enableNotifications",
	labelKey: "autoApprove.actions.enableNotifications.label",
	shortNameKey: "autoApprove.actions.enableNotifications.shortName",
	icon: "codicon-bell",
}
