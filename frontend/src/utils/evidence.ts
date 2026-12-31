import type { Evidence, ReviewDetail } from '@/types/reviewDetail'

/** The reports of the latest response, each with its requirement and the value it should replace. */
export const reportsOf = ({ evidence, policy, request, assignment }: ReviewDetail) =>
  evidence.map((report) => ({
    ...report,
    rule: policy.rules.find((rule) => rule.controlCode === report.controlCode)!,
    before: request!.items.find((item) => item.controlCode === report.controlCode)!.previousValue,
    /** The backend checks this again before it accepts anything. */
    wrongDevice: report.deviceRef !== assignment.deviceRef,
  }))

export type Report = ReturnType<typeof reportsOf>[number]

export function reviewState({ openedAt, reviewedAt }: Evidence) {
  if (reviewedAt) return { key: 'evidence.reviewed', tone: 'ok' }
  return openedAt
    ? { key: 'evidence.opened', tone: 'warn' }
    : { key: 'evidence.unopened', tone: '' }
}
