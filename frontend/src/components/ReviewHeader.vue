<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import StatusBadge from '@/components/StatusBadge.vue'
import type { ReviewDetail } from '@/types/reviewDetail'
import { localize } from '@/utils/localize'

/** The review that a screen after the dashboard is about. */
defineProps<{ review: ReviewDetail }>()

const { t, locale } = useI18n()
</script>

<template>
  <section class="panel summary" :aria-label="t('assignment.summary')">
    <dl>
      <div>
        <dt>{{ t('assignment.client') }}</dt>
        <dd>{{ review.assignment.clientRef }}</dd>
      </div>
      <div>
        <dt>{{ t('assignment.project') }}</dt>
        <dd>{{ localize(review.assignment.projectName, locale) }}</dd>
      </div>
      <div>
        <dt>{{ t('dashboard.employee') }}</dt>
        <dd>{{ localize(review.assignment.employeeName, locale) }}</dd>
      </div>
      <div>
        <dt>{{ t('dashboard.device') }}</dt>
        <dd>{{ review.assignment.deviceRef }}</dd>
      </div>
      <div>
        <dt>{{ t('dashboard.passed') }}</dt>
        <dd v-if="review.latestRun">
          {{ review.latestRun.passedCount }}/{{ review.latestRun.requiredCount }}
        </dd>
        <dd v-else>
          <span aria-hidden="true">—</span>
          <span class="sr-only">{{ t('dashboard.notAssessed') }}</span>
        </dd>
      </div>
      <div>
        <dt>{{ t('dashboard.status') }}</dt>
        <dd><StatusBadge :status="review.status" /></dd>
      </div>
    </dl>
  </section>
</template>

<style scoped>
.summary {
  margin-top: 18px;
}

dl {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin: 0;
}

dl > div {
  flex: 1;
  min-width: 130px;
}

dt {
  margin-bottom: 4px;
  color: var(--muted);
  font-size: 12px;
}

dd {
  margin: 0;
  font-weight: bold;
  overflow-wrap: anywhere;
}

@media (max-width: 760px) {
  dl > div {
    min-width: 40%;
  }
}
</style>
