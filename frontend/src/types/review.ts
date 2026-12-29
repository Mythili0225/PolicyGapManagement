import type { LocalizedName } from './session'

/** In the order of the workflow. */
export const REVIEW_STATUSES = [
  'REVIEW_REQUIREMENTS',
  'READY_TO_ASSESS',
  'EVIDENCE_NEEDED',
  'GAPS_FOUND',
  'IN_PROGRESS',
  'REVIEW_EVIDENCE',
  'READY_FOR_APPROVAL',
  'APPROVED',
] as const

export type ReviewStatus = (typeof REVIEW_STATUSES)[number]

export interface ReviewSummary {
  reviewId: number
  clientRef: string
  projectRef: string
  projectName: LocalizedName
  employeeRef: string
  employeeName: LocalizedName
  deviceRef: string
  status: ReviewStatus
  /** Null if the device has not been assessed, which is not the same as zero passes. */
  passedCount: number | null
  requiredCount: number
  openGapCount: number
  revision: number
}

export interface ReviewCounts {
  totalDevices: number
  pendingReviews: number
  approvedDevices: number
  openGaps: number
}

/** Response of GET /api/v1/reviews (A04). The counts describe exactly the listed items. */
export interface ReviewList {
  counts: ReviewCounts
  items: ReviewSummary[]
}

/** An empty value matches all. */
export interface ReviewFilters {
  clientRef: string
  status: ReviewStatus | ''
}
