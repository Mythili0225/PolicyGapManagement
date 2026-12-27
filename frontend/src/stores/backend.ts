import { defineStore } from 'pinia'
import { ref } from 'vue'

import { fetchHealth } from '@/services/health'
import type { ConnectionState, RequestFailure } from '@/types/health'
import { toRequestFailure } from '@/utils/requestFailure'

export const useBackendStore = defineStore('backend', () => {
  const state = ref<ConnectionState>('idle')
  const failure = ref<RequestFailure | null>(null)
  const checkedAt = ref<Date | null>(null)

  async function check() {
    if (state.value === 'checking') return
    state.value = 'checking'
    failure.value = null
    try {
      state.value = (await fetchHealth()) === 'UP' ? 'up' : 'unhealthy'
    } catch (error) {
      failure.value = toRequestFailure(error)
      state.value = 'failed'
    }
    checkedAt.value = new Date()
  }

  return { state, failure, checkedAt, check }
})
