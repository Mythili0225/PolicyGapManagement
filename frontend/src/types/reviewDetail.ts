import type { ReviewStatus } from './review'
import type { LocalizedName } from './session'

export type ControlCode = 'USB' | 'MAIL' | 'LOCK' | 'DISK' | 'FIREWALL'

/** A screen lock target is a number of minutes. */
export interface Rule {
  controlCode: ControlCode
  clause: string
  operator: 'EQ' | 'LTE'
  targetValue: string
  unit: string | null
}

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
    /** Confirmed by a review, this one or another. Its rules can no longer change. */
    frozen: boolean
    rules: Rule[]
  }
  /** Null until the first completed assessment. */
  latestRun: { passedCount: number; requiredCount: number } | null
}

/** Response of PUT /api/v1/reviews/{id}/policy (A06). */
export type PolicyConfirmation = Pick<
  ReviewDetail,
  'reviewId' | 'status' | 'revision' | 'policy'
> & {
  confirmedAt: string
}

/** What the officer enters on S04. */
export interface RequirementsInput {
  targets: Record<ControlCode, string | number>
  assignmentVerified: boolean
  requirementsReviewed: boolean
}
