<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import ScreenButton from '@/components/ScreenButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { ReviewSummary } from '@/types/review'
import { localize } from '@/utils/localize'
import { WORKFLOW } from '@/utils/workflow'

defineProps<{ review: ReviewSummary }>()

const { t, locale } = useI18n()
</script>

<template>
  <section class="hero" aria-labelledby="selected-review">
    <div class="heading">
      <div>
        <small>{{ review.clientRef }} · {{ review.deviceRef }}</small>
        <h2 id="selected-review">
          {{ t(review.status === 'APPROVED' ? 'selected.approved' : 'selected.title') }}
        </h2>
      </div>
      <ScreenButton :screen="WORKFLOW[review.status].screen" :review-id="review.reviewId">
        {{ t(`nextAction.${review.status}`) }}
      </ScreenButton>
    </div>
    <dl>
      <div>
        <dt>{{ t('dashboard.client') }}</dt>
        <dd>{{ review.clientRef }} · {{ localize(review.projectName, locale) }}</dd>
      </div>
      <div>
        <dt>{{ t('dashboard.employee') }}</dt>
        <dd>{{ localize(review.employeeName, locale) }}</dd>
      </div>
      <div>
        <dt>{{ t('dashboard.device') }}</dt>
        <dd>{{ review.deviceRef }}</dd>
      </div>
      <div>
        <dt>{{ t('dashboard.status') }}</dt>
        <dd><StatusBadge :status="review.status" /></dd>
      </div>
    </dl>
  </section>
</template>

<style scoped>
.hero {
  margin-top: 18px;
  padding: 20px 24px;
  border: 1px solid #bedfd8;
  border-radius: 14px;
  background: #e1f2ef;
}

.heading,
dl {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

.heading {
  align-items: center;
  justify-content: space-between;
}

h2 {
  color: #075c55;
}

dl {
  margin: 16px 0 0;
}

dl > div {
  flex: 1;
  min-width: 155px;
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
  .hero {
    padding: 15px;
  }

  dl > div {
    min-width: 40%;
  }
}
</style>
