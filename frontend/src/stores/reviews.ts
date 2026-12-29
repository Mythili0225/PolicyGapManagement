import { defineStore } from 'pinia'
import { computed, reactive, ref, watch } from 'vue'

import { fetchReviews } from '@/services/reviews'
import type { ReviewFilters, ReviewList } from '@/types/review'
import type { ApiFailure } from '@/types/session'
import { toApiFailure } from '@/utils/apiFailure'

import { useSessionStore } from './session'

const NO_FILTERS: ReviewFilters = { clientRef: '', status: '' }

/** The review list, its filters and the selected review. Kept in memory only. */
export const useReviewStore = defineStore('reviews', () => {
  const session = useSessionStore()

  const list = ref<ReviewList | null>(null)
  const clients = ref<string[]>([])
  const filters = reactive<ReviewFilters>({ ...NO_FILTERS })
  const chosenId = ref<number | null>(null)
  const loading = ref(false)
  const failure = ref<ApiFailure | null>(null)
  let latest = 0

  const filtered = computed(() => !!filters.clientRef || !!filters.status)

  /** The review the officer chose. Otherwise, or while a filter hides it, the first one still to be done. */
  const selected = computed(() => {
    const items = list.value?.items ?? []
    return (
      items.find((item) => item.reviewId === chosenId.value) ??
      items.find((item) => item.status !== 'APPROVED') ??
      items[0] ??
      null
    )
  })

  /** Reads the list for the current filters. Only the answer to the last request counts. */
  async function load() {
    const request = ++latest
    const query = { ...filters }
    loading.value = true
    failure.value = null
    try {
      const answer = await fetchReviews(query)
      if (request !== latest) return
      list.value = answer
      // A client filter hides the other clients, so their names come from the wider lists.
      const known = answer.items.map((item) => item.clientRef)
      const complete = !query.clientRef && !query.status
      clients.value = [...new Set(complete ? known : [...clients.value, ...known])].sort()
    } catch (error) {
      if (request !== latest) return
      // The previous list may not match the filters or the database any more.
      list.value = null
      failure.value = toApiFailure(error)
    } finally {
      if (request === latest) loading.value = false
    }
  }

  function clearFilters() {
    Object.assign(filters, NO_FILTERS)
    return load()
  }

  function select(reviewId: number) {
    chosenId.value = reviewId
  }

  function clear() {
    latest++
    list.value = null
    clients.value = []
    Object.assign(filters, NO_FILTERS)
    chosenId.value = null
    loading.value = false
    failure.value = null
  }

  // Nothing may stay behind when the officer signs out, the session ends or someone else signs in.
  watch(() => session.officer?.officerId, clear, { flush: 'sync' })

  return {
    list,
    clients,
    filters,
    filtered,
    selected,
    loading,
    failure,
    load,
    clearFilters,
    select,
  }
})
