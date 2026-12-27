<script setup lang="ts">
import { storeToRefs } from 'pinia'
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import { useBackendStore } from '@/stores/backend'
import { formatJst } from '@/utils/dateTime'

const { t } = useI18n()
const backend = useBackendStore()
const { state, failure, checkedAt } = storeToRefs(backend)

const pillClass = computed(
  () => ({ idle: '', checking: 'info', up: 'ok', unhealthy: 'warn', failed: 'bad' })[state.value],
)

const detail = computed(() => {
  if (failure.value) return t(`backend.detail.${failure.value}`)
  if (state.value === 'up' || state.value === 'unhealthy') return t(`backend.detail.${state.value}`)
  return ''
})
</script>

<template>
  <div class="status" role="status">
    <div class="row">
      <b>{{ t('backend.label') }}</b>
      <span class="pill" :class="pillClass">{{ t(`backend.state.${state}`) }}</span>
    </div>
    <p v-if="detail">{{ detail }}</p>
    <small v-if="checkedAt">{{ t('backend.checkedAt') }} {{ formatJst(checkedAt) }}</small>
  </div>
  <button type="button" class="primary" :disabled="state === 'checking'" @click="backend.check()">
    {{ t('backend.test') }}
  </button>
</template>

<style scoped>
.status {
  margin: 24px 0;
  padding: 18px;
  border: 1px solid var(--line);
  border-radius: 12px;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.primary {
  width: 100%;
}
</style>
