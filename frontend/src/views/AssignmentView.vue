<script setup lang="ts">
import { computed, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import DetailList from '@/components/DetailList.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ReviewHeader from '@/components/ReviewHeader.vue'
import ScreenButton from '@/components/ScreenButton.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import { useSessionStore } from '@/stores/session'
import { formatDate, formatJst } from '@/utils/dateTime'
import { localize } from '@/utils/localize'

/** S03. Shows who and what is under review. Nothing can be changed here. */
const props = defineProps<{ reviewId: string }>()

const { t, locale } = useI18n()
const router = useRouter()
const session = useSessionStore()
const detail = useReviewDetailStore()

watch(() => props.reviewId, detail.load, { immediate: true })

const groups = computed(() => {
  if (!detail.review) return null
  const { assignment, policy, confirmed, confirmedAt } = detail.review
  const row = (key: string, value: string) => ({ label: t(`assignment.${key}`), value })
  return {
    client: [row('client', assignment.clientRef)],
    project: [
      row('projectId', assignment.projectRef),
      row('projectName', localize(assignment.projectName, locale.value)),
      row('startDate', formatDate(assignment.startDate)),
      row('endDate', assignment.endDate ? formatDate(assignment.endDate) : t('assignment.notSet')),
    ],
    employee: [
      row('employeeId', assignment.employeeRef),
      row('employeeName', localize(assignment.employeeName, locale.value)),
    ],
    device: [row('deviceId', assignment.deviceRef)],
    agreement: [
      row('version', policy.version),
      row('effectiveDate', formatDate(policy.effectiveDate)),
      row('controls', String(policy.rules.length)),
      row('confirmation', t(confirmed ? 'assignment.confirmed' : 'assignment.unconfirmed')),
      ...(confirmedAt ? [row('confirmedAt', formatJst(new Date(confirmedAt)))] : []),
    ],
  }
})
</script>

<template>
  <h1>{{ t('menu.projects') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <FailureMessage v-if="detail.failure" :failure="detail.failure" />

  <p v-if="detail.loading" class="loading" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <template v-if="detail.review && groups">
    <WorkflowSteps :status="detail.review.status" />

    <ReviewHeader :review="detail.review" />

    <div class="notice" role="note">
      {{ t(detail.review.status === 'APPROVED' ? 'assignment.readOnly' : 'assignment.guidance') }}
    </div>

    <div class="cards">
      <section class="panel">
        <DetailList :title="t('assignment.clientInformation')" :rows="groups.client" />
        <DetailList :title="t('assignment.projectInformation')" :rows="groups.project" />
      </section>
      <section class="panel">
        <DetailList :title="t('assignment.employeeInformation')" :rows="groups.employee" />
        <DetailList :title="t('assignment.deviceInformation')" :rows="groups.device" />
      </section>
      <section class="panel">
        <DetailList :title="t('assignment.agreementInformation')" :rows="groups.agreement" />
      </section>
    </div>
  </template>

  <div class="buttons">
    <button type="button" @click="router.push({ name: 'home' })">{{ t('assignment.back') }}</button>
    <button
      v-if="detail.failure && detail.failure.key !== 'M03'"
      type="button"
      class="primary"
      @click="detail.load(reviewId)"
    >
      {{ t('dashboard.retry') }}
    </button>
    <ScreenButton v-if="detail.review" screen="requirements" :review-id="detail.review.reviewId">
      {{ t('assignment.next') }}
    </ScreenButton>
  </div>
</template>

<style scoped>
.cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(300px, 100%), 1fr));
  gap: 15px;
}

.group + .group {
  margin-top: 22px;
}
</style>
