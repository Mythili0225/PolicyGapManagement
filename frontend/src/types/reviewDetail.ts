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
 * What the simulated IT response reports. LOCK_6 leaves the screen lock one minute above its limit. In
 * WRONG_DEVICE, one report names another device, so the officer can only return the response.
 */
export type Scenario = 'ALL_FIXED' | 'LOCK_6' | 'WRONG_DEVICE'

/** One version of the IT response. */
export interface ItResponse {
  responseId: number
  version: number
  submittedAt: string
  decision: 'PENDING' | 'ACCEPTED' | 'RETURNED'
  returnReason: string | null
}

export interface CorrectionRequest {
  correctionId: number
  /** The run whose gaps it covers. */
  runId: number
  status: 'OPEN' | 'CLOSED'
  ownerTeam: string
  dueDate: string
  instructions: string
  /** The previous value is the one that caused the gap. */
  items: {
    itemId: number
    controlCode: ControlCode
    requestedValue: string
    previousValue: string
  }[]
  /** Every version, latest first. */
  history: ItResponse[]
  /** What can be simulated now. Empty if the request waits for no response or the demo is off. */
  scenarios: Scenario[]
}

/** Describes a report of the latest response. The file itself stays on the server. */
export interface Evidence {
  evidenceId: number
  controlCode: ControlCode
  deviceRef: string
  tester: string
  testedAt: string
  procedure: string
  observedValue: string
  result: string
  /** When the officer opened the report, and when they marked it as reviewed. */
  openedAt: string | null
  reviewedAt: string | null
}

/** A report that settled a gap. The previous value is the one that caused it. */
export interface AcceptedEvidence {
  correctionId: number
  version: number
  previousValue: string
  report: Evidence
}

export type ApprovalCheck =
  'REQUIREMENTS_CONFIRMED' | 'CONTROLS_PASSED' | 'CORRECTIONS_CLOSED' | 'EVIDENCE_REVIEWED'

export interface Approval {
  runId: number
  approvedBy: LocalizedName
  approvedAt: string
}

/**
 * Response of GET /api/v1/reviews/{id} (A05), as far as the screens use it. Dates are YYYY-MM-DD, times are
 * ISO 8601 in UTC.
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
  /** The most recent request. It can belong to an earlier run. */
  request: CorrectionRequest | null
  evidence: Evidence[]
  /** The first completed assessment. The same as the latest one if nothing was corrected. */
  initialRun: Run | null
  /** Accepted reports of every request, first one first. */
  acceptedEvidence: AcceptedEvidence[]
  /** What has to be true before the device can be approved, as the backend sees it. */
  approvalChecks: { code: ApprovalCheck; passed: boolean }[]
  /** Null until the device is approved. */
  approval: Approval | null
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

/** Response of POST /api/v1/reviews/{id}/corrections (A08). */
export type CorrectionAnswer = Pick<ReviewDetail, 'reviewId' | 'status' | 'revision'> & {
  request: CorrectionRequest
}

/** What the officer enters on S06. The due date is YYYY-MM-DD. */
export interface CorrectionInput {
  dueDate: string
  instructions: string
}

/** Response of POST /api/v1/corrections/{id}/simulate (A09). */
export type SimulationAnswer = CorrectionAnswer & Pick<ReviewDetail, 'evidence'>

/** Response of PUT /api/v1/evidence/{id}/review (A11). */
export type MarkAnswer = Pick<ReviewDetail, 'reviewId' | 'revision'> &
  Pick<Evidence, 'evidenceId' | 'openedAt' | 'reviewedAt'>

/** Response of POST /api/v1/responses/{id}/return (A12). */
export type ReturnAnswer = CorrectionAnswer

/** Response of POST /api/v1/responses/{id}/accept (A13). The request it closes belongs to the run before. */
export type AcceptanceAnswer = CorrectionAnswer & { latestRun: Run }

/** Response of POST /api/v1/reviews/{id}/approval (A14). */
export type ApprovalAnswer = Pick<ReviewDetail, 'reviewId' | 'status' | 'revision'> & Approval

/** What the officer enters on S05. The time is in JST, as a date and time field gives it. */
export interface AssessmentInput {
  source: string
  observedAt: string
  values: Record<ControlCode, string | number>
}
