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

export type Outcome = 'PASS' | 'GAP' | 'UNVERIFIED'

/** A device value as IT reported it. Null where a draft is incomplete. */
export interface Setting {
  controlCode: ControlCode
  observedValue: string | null
  source: string | null
  observedAt: string | null
  verified: boolean
}

export interface Finding {
  controlCode: ControlCode
  effectiveValue: string
  outcome: Outcome
}

export interface Run {
  runId: number
  runNo: number
  assessedAt: string
  passedCount: number
  requiredCount: number
  findings: Finding[]
}

/**
 * Response of GET /api/v1/reviews/{id} (A05), as far as the screens use it. It also has request and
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
  /** Values of the first run, or its draft. Empty if none were recorded. */
  settings: Setting[]
  /** Null until the first completed assessment. */
  latestRun: Run | null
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

/** Response of POST /api/v1/reviews/{id}/runs (A07). Without a runId, it is a draft. */
export type AssessmentAnswer = Pick<ReviewDetail, 'reviewId' | 'status' | 'revision' | 'settings'> &
  (Run | { runId?: undefined })

/** What the officer enters on S05. The time is in JST, as a date and time field gives it. */
export interface AssessmentInput {
  source: string
  observedAt: string
  values: Record<ControlCode, string | number>
}
