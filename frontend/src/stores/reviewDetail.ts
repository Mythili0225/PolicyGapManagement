import { defineStore } from 'pinia'
import { ref, watch } from 'vue'

import {
  acceptResponse,
  approveReview,
  assessDevice,
  confirmPolicy,
  fetchReview,
  markEvidence,
  requestCorrection,
  returnResponse,
  simulateResponse,
} from '@/services/reviews'
import type {
  AssessmentInput,
  CorrectionInput,
  RequirementsInput,
  ReviewDetail,
  Scenario,
} from '@/types/reviewDetail'
import type { ApiFailure } from '@/types/session'
import { toApiFailure, toSaveFailure } from '@/utils/apiFailure'

import { useReviewStore } from './reviews'
import { useSessionStore } from './session'

/** The review shown on the screens after the dashboard. Kept in memory only. */
export const useReviewDetailStore = defineStore('reviewDetail', () => {
  const session = useSessionStore()
  const reviews = useReviewStore()

  const review = ref<ReviewDetail | null>(null)
  const loading = ref(false)
  const failure = ref<ApiFailure | null>(null)
  const saving = ref(false)
  const saveFailure = ref<ApiFailure | null>(null)
  let latest = 0

  function clear() {
    latest++
    review.value = null
    loading.value = false
    failure.value = null
    saving.value = false
    saveFailure.value = null
  }

  /** Reads a review by the ID in the address. Only the answer to the last request counts. */
  async function load(reviewId: string) {
    clear()
    if (!/^[1-9]\d*$/.test(reviewId)) {
      failure.value = { key: 'M03' }
      return
    }
    const request = latest
    loading.value = true
    try {
      const answer = await fetchReview(reviewId)
      if (request !== latest) return
      review.value = answer
      // The dashboard shows the same review when the officer returns.
      reviews.select(answer.reviewId)
    } catch (error) {
      if (request === latest) failure.value = toApiFailure(error)
    } finally {
      if (request === latest) loading.value = false
    }
  }

  /** Sends a command and shows its result. Returns whether it succeeded. Does nothing while another one runs. */
  async function save(
    command: (token: string, current: ReviewDetail) => Promise<Partial<ReviewDetail>>,
  ): Promise<boolean> {
    const current = review.value
    if (!current || saving.value) return false
    const request = latest
    saving.value = true
    saveFailure.value = null
    try {
      const answer = await session.withToken((token) => command(token, current))
      // The dashboard counts and statuses have changed, even if the officer has moved on.
      if (reviews.list) void reviews.load()
      if (request !== latest) return false
      review.value = { ...current, ...answer }
      return true
    } catch (error) {
      if (request === latest) saveFailure.value = toSaveFailure(error)
      return false
    } finally {
      if (request === latest) saving.value = false
    }
  }

  /** S04 */
  const confirm = (input: RequirementsInput) =>
    save(async (token, current) => ({
      ...(await confirmPolicy(token, current, input)),
      confirmed: true,
    }))

  /** S05. An incomplete report becomes a draft without a run. */
  const assess = (input: AssessmentInput) =>
    save(async (token, current) => {
      const { status, revision, settings, ...run } = await assessDevice(token, current, input)
      return { status, revision, settings, latestRun: run.runId === undefined ? null : run }
    })

  /** S06. The reports of an earlier request do not belong to the new one. */
  const correct = (input: CorrectionInput) =>
    save(async (token, current) => {
      const { status, revision, request } = await requestCorrection(token, current, input)
      return { status, revision, request, evidence: [] }
    })

  /** S06, for the demo only. */
  const simulate = (scenario: Scenario) =>
    save(async (token, current) => {
      const answer = await simulateResponse(token, current, scenario)
      const { status, revision, request, evidence } = answer
      return { status, revision, request, evidence }
    })

  /** S07 */
  const mark = (evidenceId: number, action: 'OPEN' | 'REVIEW') =>
    save(async (token, current) => {
      const answer = await markEvidence(token, current, evidenceId, action)
      const { revision, openedAt, reviewedAt } = answer
      const evidence = current.evidence.map((report) =>
        report.evidenceId === evidenceId ? { ...report, openedAt, reviewedAt } : report,
      )
      return { revision, evidence }
    })

  /** S07. The request stays open for a new version. */
  const returnToIt = (reason: string) =>
    save(async (token, current) => {
      const { status, revision, request } = await returnResponse(token, current, reason)
      return { status, revision, request }
    })

  /** S07. Leads to a new assessment, which can still have gaps. */
  const accept = () =>
    save(async (token, current) => {
      const { status, revision, latestRun, request } = await acceptResponse(token, current)
      return { status, revision, latestRun, request }
    })

  /** S08. Final: the review can only be read afterwards. */
  const approve = () =>
    save(async (token, current) => {
      const answer = await approveReview(token, current)
      const { status, revision, runId, approvedBy, approvedAt } = answer
      return { status, revision, approval: { runId, approvedBy, approvedAt } }
    })

  // Nothing may stay behind when the officer signs out, the session ends or someone else signs in.
  watch(() => session.officer?.officerId, clear, { flush: 'sync' })

  return {
    review,
    loading,
    failure,
    saving,
    saveFailure,
    load,
    confirm,
    assess,
    correct,
    simulate,
    mark,
    returnToIt,
    accept,
    approve,
  }
})
