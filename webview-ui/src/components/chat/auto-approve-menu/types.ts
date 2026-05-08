import { AutoApprovalSettings } from "@shared/AutoApprovalSettings"

export interface ActionMetadata {
	id: keyof AutoApprovalSettings["actions"] | "enableNotifications"
	labelKey: string
	shortNameKey: string
	icon: string
	subAction?: ActionMetadata
	sub?: boolean
	parentActionId?: string
}
