import type { ReviewStatus } from './review'
import type { LocalizedName } from './session'

/**
 * Response of GET /api/v1/reviews/{id} (A05), as far as the screens use it. It also has settings, request and
 * evidence. Dates are YYYY-MM-DD, times are ISO 8601 in UTC.
 */
export interface ReviewDetail {
  reviewId: number
  status: ReviewStatus
  revision: number
  confirmed: boolean
  confirmedAt: string | null
  assignment: {
    clientRef: string
    projectRef: string
    projectName: LocalizedName
    employeeRef: string
    employeeName: LocalizedName
    deviceRef: string
    startDate: string
    endDate: string | null
  }
  policy: {
    policyId: number
    version: string
    effectiveDate: string
    rules: { controlCode: string }[]
  }
  /** Null until the first completed assessment. */
  latestRun: { passedCount: number; requiredCount: number } | null
}
