import { render } from "@testing-library/react"
import { describe, expect, it } from "vitest"
import { ErrorBlockTitle } from "../ErrorBlockTitle"

const renderTitle = (props: Parameters<typeof ErrorBlockTitle>[0]) => {
	let result: ReturnType<typeof ErrorBlockTitle> | undefined
	const Probe = () => {
		result = ErrorBlockTitle(props)
		return null
	}
	render(<Probe />)
	return result!
}

describe("ErrorBlockTitle", () => {
	it("should return icon and title for API request cancelled", () => {
		const [icon, title] = renderTitle({ apiReqCancelReason: "user_cancelled" })

		expect(icon).toBeDefined()
		expect(title).toBeDefined()
	})

	it("should return icon and title for completed API request", () => {
		const [icon, title] = renderTitle({ cost: 0.001 })

		expect(icon).toBeDefined()
		expect(title).toBeDefined()
	})

	it("should return icon and title for failed API request", () => {
		const [icon, title] = renderTitle({ apiRequestFailedMessage: "Request failed" })

		expect(icon).toBeDefined()
		expect(title).toBeDefined()
	})

	it("should return icon and title for retry status", () => {
		const [icon, title] = renderTitle({
			retryStatus: {
				attempt: 2,
				maxAttempts: 3,
				delaySec: 5,
			},
		})

		expect(icon).toBeDefined()
		expect(title).toBeDefined()
	})

	it("should return icon and title for default API request", () => {
		const [icon, title] = renderTitle({})

		expect(icon).toBeDefined()
		expect(title).toBeDefined()
	})
})
