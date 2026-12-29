<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import { useReviewStore } from '@/stores/reviews'
import { REVIEW_STATUSES } from '@/types/review'

const { t } = useI18n()
const reviews = useReviewStore()

/** The chosen client stays an option even if it is unknown, so the filter never looks empty. */
const clients = computed(() => {
  const { clientRef } = reviews.filters
  return clientRef && !reviews.clients.includes(clientRef)
    ? [...reviews.clients, clientRef]
    : reviews.clients
})
</script>

<template>
  <div class="filters" role="group" :aria-label="t('filters.label')">
    <select
      v-model="reviews.filters.clientRef"
      :aria-label="t('filters.client')"
      @change="reviews.load()"
    >
      <option value="">{{ t('filters.allClients') }}</option>
      <option v-for="client in clients" :key="client" :value="client">{{ client }}</option>
    </select>
    <select
      v-model="reviews.filters.status"
      :aria-label="t('filters.status')"
      @change="reviews.load()"
    >
      <option value="">{{ t('filters.allStatuses') }}</option>
      <option v-for="status in REVIEW_STATUSES" :key="status" :value="status">
        {{ t(`status.${status}`) }}
      </option>
    </select>
    <button type="button" :disabled="!reviews.filtered" @click="reviews.clearFilters()">
      {{ t('filters.clear') }}
    </button>
    <button type="button" :disabled="reviews.loading" @click="reviews.load()">
      {{ t('filters.refresh') }}
    </button>
  </div>
</template>

<style scoped>
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

@media (max-width: 760px) {
  .filters {
    width: 100%;
  }

  .filters > * {
    flex: 1 0 40%;
    min-width: 0;
  }
}
</style>
