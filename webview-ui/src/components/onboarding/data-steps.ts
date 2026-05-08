export enum NEW_USER_TYPE {
	FREE = "free",
	POWER = "power",
	BYOK = "byok",
}

type UserTypeSelection = {
	titleKey: string
	descriptionKey: string
	type: NEW_USER_TYPE
}

type ButtonConfig = {
	textKey: string
	action: "signin" | "next" | "back" | "done" | "signup"
	variant: "default" | "secondary"
}

type StepConfig = {
	titleKey: string
	descriptionKey?: string
	buttons: readonly ButtonConfig[]
}

export const STEP_CONFIG: Record<0 | 2 | NEW_USER_TYPE, StepConfig> = {
	0: {
		titleKey: "steps.intro.title",
		descriptionKey: "steps.intro.description",
		buttons: [
			{ textKey: "buttons.continue", action: "next", variant: "default" },
			{ textKey: "buttons.loginToCline", action: "signin", variant: "secondary" },
		],
	},
	[NEW_USER_TYPE.FREE]: {
		titleKey: "steps.free.title",
		buttons: [
			{ textKey: "buttons.createAccount", action: "signup", variant: "default" },
			{ textKey: "buttons.back", action: "back", variant: "secondary" },
		],
	},
	[NEW_USER_TYPE.POWER]: {
		titleKey: "steps.power.title",
		buttons: [
			{ textKey: "buttons.createAccount", action: "signup", variant: "default" },
			{ textKey: "buttons.back", action: "back", variant: "secondary" },
		],
	},
	[NEW_USER_TYPE.BYOK]: {
		titleKey: "steps.byok.title",
		buttons: [
			{ textKey: "buttons.continue", action: "done", variant: "default" },
			{ textKey: "buttons.back", action: "back", variant: "secondary" },
		],
	},
	2: {
		titleKey: "steps.finalize.title",
		descriptionKey: "steps.finalize.description",
		buttons: [{ textKey: "buttons.back", action: "back", variant: "secondary" }],
	},
} as const

export const USER_TYPE_SELECTIONS: UserTypeSelection[] = [
	{ titleKey: "userType.free.title", descriptionKey: "userType.free.description", type: NEW_USER_TYPE.FREE },
	{ titleKey: "userType.power.title", descriptionKey: "userType.power.description", type: NEW_USER_TYPE.POWER },
	{ titleKey: "userType.byok.title", descriptionKey: "userType.byok.description", type: NEW_USER_TYPE.BYOK },
]
