import { defineStore } from 'pinia'
import { ref, watch } from 'vue'

import { confirmPolicy, fetchReview } from '@/services/reviews'
import type { RequirementsInput, ReviewDetail } from '@/types/reviewDetail'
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

  /** Confirms the requirements. Returns whether it succeeded. Does nothing while another attempt runs. */
  async function confirm(input: RequirementsInput): Promise<boolean> {
    const current = review.value
    if (!current || saving.value) return false
    const request = latest
    saving.value = true
    saveFailure.value = null
    try {
      const answer = await session.withToken((token) => confirmPolicy(token, current, input))
      // The dashboard counts and statuses have changed, even if the officer has moved on.
      if (reviews.list) void reviews.load()
      if (request !== latest) return false
      review.value = { ...current, ...answer, confirmed: true }
      return true
    } catch (error) {
      if (request === latest) saveFailure.value = toSaveFailure(error)
      return false
    } finally {
      if (request === latest) saving.value = false
    }
  }

  // Nothing may stay behind when the officer signs out, the session ends or someone else signs in.
  watch(() => session.officer?.officerId, clear, { flush: 'sync' })

  return { review, loading, failure, saving, saveFailure, load, confirm }
})
