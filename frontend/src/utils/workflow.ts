import type { ReviewStatus } from '@/types/review'

/** Menu entries in order. Each is also the name of its route, so an entry works once its route exists. */
export const SCREENS = [
  'home',
  'projects',
  'requirements',
  'devices',
  'gaps',
  'approval',
  'history',
] as const

export type Screen = (typeof SCREENS)[number]

export const STEPS = [
  'requirements',
  'assessment',
  'correction',
  'verification',
  'approval',
  'report',
] as const

interface StatusInfo {
  /** The step the review has reached. */
  step: (typeof STEPS)[number]
  /** Where the officer continues. */
  screen: Screen
  /** Color of the badge. The text carries the meaning. */
  tone: '' | 'ok' | 'bad' | 'warn' | 'info'
}

/** Missing device settings are completed on the device screen (Detailed Design, ST-03 and ST-04). */
export const WORKFLOW: Record<ReviewStatus, StatusInfo> = {
  REVIEW_REQUIREMENTS: { step: 'requirements', screen: 'projects', tone: '' },
  READY_TO_ASSESS: { step: 'assessment', screen: 'devices', tone: 'info' },
  EVIDENCE_NEEDED: { step: 'assessment', screen: 'devices', tone: 'warn' },
  GAPS_FOUND: { step: 'correction', screen: 'gaps', tone: 'bad' },
  IN_PROGRESS: { step: 'correction', screen: 'gaps', tone: 'warn' },
  REVIEW_EVIDENCE: { step: 'verification', screen: 'gaps', tone: 'info' },
  READY_FOR_APPROVAL: { step: 'approval', screen: 'approval', tone: 'info' },
  APPROVED: { step: 'report', screen: 'approval', tone: 'ok' },
}
