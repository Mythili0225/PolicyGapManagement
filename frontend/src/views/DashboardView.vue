<script setup lang="ts">
import { nextTick, onMounted, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

import FailureMessage from '@/components/FailureMessage.vue'
import ReviewFilters from '@/components/ReviewFilters.vue'
import ReviewTable from '@/components/ReviewTable.vue'
import SelectedReview from '@/components/SelectedReview.vue'
import SummaryCards from '@/components/SummaryCards.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewStore } from '@/stores/reviews'
import { useSessionStore } from '@/stores/session'

const { t } = useI18n()
const session = useSessionStore()
const reviews = useReviewStore()
const details = useTemplateRef('details')

onMounted(reviews.load)

/** Shows the review above the list. Once S03 exists, this is the place to go there instead. */
async function open(reviewId: number) {
  reviews.select(reviewId)
  await nextTick()
  details.value?.focus()
}
</script>

<template>
  <div class="title">
    <h1>{{ t('dashboard.title') }}</h1>
    <ReviewFilters />
  </div>
  <FailureMessage v-if="session.failure" :failure="session.failure" />

  <template v-if="reviews.failure">
    <FailureMessage :failure="reviews.failure" />
    <button type="button" class="primary" @click="reviews.load()">
      {{ t('dashboard.retry') }}
    </button>
  </template>

  <p v-if="reviews.loading" :class="reviews.list ? 'sr-only' : 'loading'" role="status">
    <span v-if="!reviews.list" class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <div v-if="reviews.list" class="content" :aria-busy="reviews.loading">
    <SummaryCards :counts="reviews.list.counts" />
    <div v-if="reviews.selected" ref="details" class="details" tabindex="-1">
      <SelectedReview :review="reviews.selected" />
      <WorkflowSteps :status="reviews.selected.status" />
    </div>
    <section>
      <h2 id="review-list">{{ t('dashboard.reviews') }}</h2>
      <ReviewTable
        v-if="reviews.list.items.length"
        :reviews="reviews.list.items"
        :selected-id="reviews.selected?.reviewId"
        @open="open"
      />
      <p v-else class="empty" role="status">
        {{ t(reviews.filtered ? 'dashboard.noMatch' : 'dashboard.empty') }}
      </p>
    </section>
  </div>
</template>

<style scoped>
.title {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
}

.loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 15vh;
}

.content[aria-busy='true'] {
  opacity: 0.55;
}

.details {
  scroll-margin: 10px;
  outline: none;
}

section {
  margin-top: 18px;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
}

h2 {
  padding: 21px 23px;
}

.empty {
  margin: 0;
  padding: 32px 23px;
  border-top: 1px solid #e3ecec;
  text-align: center;
}

@media (max-width: 760px) {
  h2 {
    padding: 15px;
  }
}
</style>
