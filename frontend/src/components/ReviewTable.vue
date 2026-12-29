<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import StatusBadge from '@/components/StatusBadge.vue'
import type { ReviewSummary } from '@/types/review'
import { localize } from '@/utils/localize'

defineProps<{ reviews: ReviewSummary[]; selectedId?: number | undefined }>()
defineEmits<{ open: [reviewId: number] }>()

const { t, locale } = useI18n()
</script>

<template>
  <div class="scroll">
    <table aria-labelledby="review-list">
      <thead>
        <tr>
          <th scope="col">{{ t('dashboard.client') }}</th>
          <th scope="col">{{ t('dashboard.employee') }}</th>
          <th scope="col">{{ t('dashboard.device') }}</th>
          <th scope="col">{{ t('dashboard.passed') }}</th>
          <th scope="col">{{ t('dashboard.status') }}</th>
          <th scope="col">{{ t('dashboard.action') }}</th>
        </tr>
      </thead>
      <tbody>
        <tr
          v-for="review in reviews"
          :key="review.reviewId"
          :class="{ selected: review.reviewId === selectedId }"
        >
          <td>
            {{ review.clientRef }}
            <small>{{ localize(review.projectName, locale) }}</small>
          </td>
          <td>{{ localize(review.employeeName, locale) }}</td>
          <td>{{ review.deviceRef }}</td>
          <td>
            <template v-if="review.passedCount === null">
              <span aria-hidden="true">—</span>
              <span class="sr-only">{{ t('dashboard.notAssessed') }}</span>
            </template>
            <template v-else>
              {{ review.passedCount }}/{{ review.requiredCount }}
              <div class="progress" aria-hidden="true">
                <i :style="{ width: `${(review.passedCount / review.requiredCount) * 100}%` }"></i>
              </div>
            </template>
          </td>
          <td><StatusBadge :status="review.status" /></td>
          <td>
            <button
              type="button"
              class="link"
              :aria-label="`${t('dashboard.open')}: ${review.clientRef} · ${review.deviceRef}`"
              :aria-pressed="review.reviewId === selectedId"
              @click="$emit('open', review.reviewId)"
            >
              {{ t('dashboard.open') }} <span aria-hidden="true">→</span>
            </button>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
/* Positioned, so that the hidden texts scroll with the table and do not widen the page. */
.scroll {
  position: relative;
  overflow: auto;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  text-align: left;
  white-space: nowrap;
}

th,
td {
  padding: 15px 19px;
  border-top: 1px solid #e3ecec;
}

th {
  background: #f7f9fa;
  color: #496372;
  font-size: 12px;
}

tbody tr:hover {
  background: #f8fcfb;
}

.selected td:first-child {
  box-shadow: inset 4px 0 var(--green);
}

.progress {
  min-width: 85px;
  height: 7px;
  margin-top: 7px;
  overflow: hidden;
  border-radius: 10px;
  background: #e6edee;
}

.progress i {
  display: block;
  height: 100%;
  background: #008477;
}

@media (max-width: 760px) {
  th,
  td {
    padding: 12px;
  }
}
</style>
