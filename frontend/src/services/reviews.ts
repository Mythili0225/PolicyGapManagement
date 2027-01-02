import { isAxiosError } from 'axios'

import type { ReviewFilters, ReviewList } from '@/types/review'
import type {
  AcceptanceAnswer,
  ApprovalAnswer,
  AssessmentAnswer,
  AssessmentInput,
  CorrectionAnswer,
  CorrectionInput,
  MarkAnswer,
  PolicyConfirmation,
  RequirementsInput,
  ReturnAnswer,
  ReviewDetail,
  Scenario,
  SimulationAnswer,
} from '@/types/reviewDetail'
import { fromJstInput } from '@/utils/dateTime'

import { http } from './http'

export const REVIEWS_URL = '/api/v1/reviews'

/** A04 */
export async function fetchReviews({ clientRef, status }: ReviewFilters): Promise<ReviewList> {
  const { data } = await http.get<ReviewList>(REVIEWS_URL, {
    params: { clientRef: clientRef || undefined, status: status || undefined },
  })
  if (!Array.isArray(data.items) || !data.counts)
    throw new Error('The response is not a review list')
  return data
}

/** A05 */
export async function fetchReview(reviewId: string): Promise<ReviewDetail> {
  const { data } = await http.get<ReviewDetail>(`${REVIEWS_URL}/${reviewId}`)
  if (!data.assignment || !data.policy) throw new Error('The response is not a review')
  return data
}

/** A06. Confirms the version the officer has seen, with the values entered. */
export async function confirmPolicy(
  token: string,
  { reviewId, revision, policy }: ReviewDetail,
  { targets, ...declarations }: RequirementsInput,
): Promise<PolicyConfirmation> {
  const body = {
    version: policy.version,
    effectiveDate: policy.effectiveDate,
    rules: policy.rules.map(({ controlCode, clause, operator }) => ({
      controlCode,
      clause,
      operator,
      targetValue: String(targets[controlCode]),
    })),
    ...declarations,
  }
  const { data } = await http.put<PolicyConfirmation>(`${REVIEWS_URL}/${reviewId}/policy`, body, {
    headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` },
  })
  if (!data.policy || !data.confirmedAt) throw new Error('The response is not a confirmation')
  return data
}

/** A07. Sends what is known. The backend decides whether that is an assessment or a draft. */
export async function assessDevice(
  token: string,
  { reviewId, revision }: ReviewDetail,
  { source, observedAt, values }: AssessmentInput,
): Promise<AssessmentAnswer> {
  const body = {
    source: source || null,
    observedAt: observedAt ? fromJstInput(observedAt) : null,
    values: Object.fromEntries(
      Object.entries(values).map(([code, value]) => [code, value === '' ? null : value]),
    ),
  }
  const { data } = await http.post<AssessmentAnswer>(`${REVIEWS_URL}/${reviewId}/runs`, body, {
    headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` },
  })
  if (!Array.isArray(data.settings) || (data.runId !== undefined && !Array.isArray(data.findings)))
    throw new Error('The response is not an assessment')
  return data
}

/** A08. The backend finds the gaps of the run itself. Only the IT team corrects devices. */
export async function requestCorrection(
  token: string,
  { reviewId, revision, latestRun }: ReviewDetail,
  { dueDate, instructions }: CorrectionInput,
): Promise<CorrectionAnswer> {
  const { data } = await http.post<CorrectionAnswer>(
    `${REVIEWS_URL}/${reviewId}/corrections`,
    { runId: latestRun?.runId, ownerTeam: 'IT', dueDate, instructions },
    { headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` } },
  )
  if (!data.request) throw new Error('The response is not a correction request')
  return data
}

/** A09. The backend also writes and stores the reports, which can take longer than other calls. */
export async function simulateResponse(
  token: string,
  { revision, request }: ReviewDetail,
  scenario: Scenario,
): Promise<SimulationAnswer> {
  const { data } = await http.post<SimulationAnswer>(
    `/api/v1/corrections/${request?.correctionId}/simulate`,
    { scenario },
    { headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` }, timeout: 30_000 },
  )
  if (!data.request || !Array.isArray(data.evidence))
    throw new Error('The response is not an IT response')
  return data
}

/** A11. OPEN once the report is on the screen, REVIEW when the officer has checked it. */
export async function markEvidence(
  token: string,
  { revision }: ReviewDetail,
  evidenceId: number,
  action: 'OPEN' | 'REVIEW',
): Promise<MarkAnswer> {
  const { data } = await http.put<MarkAnswer>(
    `/api/v1/evidence/${evidenceId}/review`,
    { action },
    { headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` } },
  )
  if (!data.openedAt) throw new Error('The response is not a review mark')
  return data
}

/** A12 */
export async function returnResponse(
  token: string,
  { revision, request }: ReviewDetail,
  reason: string,
): Promise<ReturnAnswer> {
  const { data } = await http.post<ReturnAnswer>(
    `/api/v1/responses/${request?.history[0]?.responseId}/return`,
    { reason },
    { headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` } },
  )
  if (!data.request) throw new Error('The response is not a returned response')
  return data
}

/** A13. Sends no values. The backend compares what the stored reports say. */
export async function acceptResponse(
  token: string,
  { revision, request }: ReviewDetail,
): Promise<AcceptanceAnswer> {
  const { data } = await http.post<AcceptanceAnswer>(
    `/api/v1/responses/${request?.history[0]?.responseId}/accept`,
    undefined,
    { headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` } },
  )
  if (!data.request || !Array.isArray(data.latestRun?.findings))
    throw new Error('The response is not an assessment')
  return data
}

/** A14. Names the assessment the officer has seen. The backend adds who approved it, and when. */
export async function approveReview(
  token: string,
  { reviewId, revision, latestRun }: ReviewDetail,
): Promise<ApprovalAnswer> {
  const { data } = await http.post<ApprovalAnswer>(
    `${REVIEWS_URL}/${reviewId}/approval`,
    { runId: latestRun?.runId, confirmed: true },
    { headers: { 'X-CSRF-TOKEN': token, 'If-Match': `"${revision}"` } },
  )
  if (!data.approvedAt) throw new Error('The response is not an approval')
  return data
}

/** A15. The backend generates the report and records that, so call it only when the officer asks for one. */
export const fetchReport = (reviewId: number, format: 'csv' | 'print', lang: 'ja' | 'en') =>
  fetchFile(`${REVIEWS_URL}/${reviewId}/report`, format === 'csv' ? 'text/csv' : 'text/html', {
    format,
    lang,
  })

/** A10. The report of any version, in both languages. */
export const fetchEvidence = (evidenceId: number) =>
  fetchFile(`/api/v1/evidence/${evidenceId}`, 'application/pdf')

/** The agreement PDF of a review. An addition of the prototype, not one of the designed operations. */
export const fetchAgreement = (reviewId: number, lang: 'ja' | 'en') =>
  fetchFile(`${REVIEWS_URL}/${reviewId}/agreement`, 'application/pdf', { lang })

async function fetchFile(
  url: string,
  type: string,
  params?: Record<string, string>,
): Promise<Blob> {
  try {
    const { data } = await http.get<Blob>(url, { params, responseType: 'blob' })
    if (data.type.split(';')[0] !== type) throw new Error(`The response is not ${type}`)
    return data
  } catch (error) {
    // An error arrives as a file too. Its message key is in the text.
    if (isAxiosError(error) && error.response?.data instanceof Blob)
      error.response.data = await error.response.data
        .text()
        .then(JSON.parse)
        .catch(() => null)
    throw error
  }
}
