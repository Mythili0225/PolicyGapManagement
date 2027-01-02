<script setup lang="ts">
import { computed, nextTick, ref, useId, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import ApprovalSummary from '@/components/ApprovalSummary.vue'
import DetailList from '@/components/DetailList.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import ReportPanel from '@/components/ReportPanel.vue'
import ReviewHeader from '@/components/ReviewHeader.vue'
import ScreenButton from '@/components/ScreenButton.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import { useSessionStore } from '@/stores/session'
import { formatDate, formatJst } from '@/utils/dateTime'
import { localize } from '@/utils/localize'
import { WORKFLOW } from '@/utils/workflow'

/** S08. The final decision, and the report once the device is approved. */
const props = defineProps<{ reviewId: string }>()

const { t, locale } = useI18n()
const router = useRouter()
const session = useSessionStore()
const detail = useReviewDetailStore()
const hint = useId()

const confirmed = ref(false)
const asking = ref(false)
const justApproved = ref(false)
const message = useTemplateRef('message')

watch(
  () => props.reviewId,
  (reviewId) => {
    justApproved.value = false
    return detail.load(reviewId)
  },
  { immediate: true },
)

// The confirmation applies to the assessment the officer has seen, not to a later one.
watch(
  () => [detail.review?.reviewId, detail.review?.latestRun?.runId],
  () => {
    confirmed.value = false
    asking.value = false
  },
)

const status = computed(() => detail.review?.status)
/** The backend decides this, and checks it again when it saves the approval. */
const eligible = computed(
  () =>
    status.value === 'READY_FOR_APPROVAL' &&
    detail.review!.approvalChecks.every((check) => check.passed),
)

const notice = computed(() => {
  if (justApproved.value) return 'approval.success'
  if (status.value === 'APPROVED') return 'assignment.readOnly'
  if (eligible.value) return 'approval.guidance'
  return detail.review?.latestRun ? 'approval.notReady' : 'approval.notAssessed'
})

const assignmentRows = computed(() => {
  const { assignment } = detail.review!
  return [
    { label: t('assignment.client'), value: assignment.clientRef },
    { label: t('assignment.projectId'), value: assignment.projectRef },
    { label: t('assignment.projectName'), value: localize(assignment.projectName, locale.value) },
    { label: t('assignment.employeeId'), value: assignment.employeeRef },
    { label: t('assignment.employeeName'), value: localize(assignment.employeeName, locale.value) },
    { label: t('assignment.deviceId'), value: assignment.deviceRef },
    { label: t('assignment.startDate'), value: formatDate(assignment.startDate) },
    {
      label: t('assignment.endDate'),
      value: assignment.endDate ? formatDate(assignment.endDate) : t('assignment.notSet'),
    },
  ]
})

const agreementRows = computed(() => {
  const { policy, confirmedAt } = detail.review!
  return [
    { label: t('assignment.version'), value: policy.version },
    { label: t('assignment.effectiveDate'), value: formatDate(policy.effectiveDate) },
    {
      label: t('requirements.confirmedAt'),
      value: confirmedAt ? formatJst(new Date(confirmedAt)) : t('requirements.unconfirmed'),
    },
  ]
})

const approvalRows = computed(() => {
  const { approvedBy, approvedAt } = detail.review!.approval!
  return [
    { label: t('dashboard.status'), value: t('status.APPROVED') },
    { label: t('approval.approvedBy'), value: localize(approvedBy, locale.value) },
    { label: t('approval.approvedAt'), value: formatJst(new Date(approvedAt)) },
  ]
})

function ask() {
  detail.saveFailure = null
  asking.value = true
}

async function approve() {
  const saved = await detail.approve()
  asking.value = false
  if (!saved) return
  justApproved.value = true
  await nextTick()
  message.value?.focus()
}

function reload() {
  justApproved.value = false
  return detail.load(props.reviewId)
}
</script>

<template>
  <h1>{{ t('approval.title') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <FailureMessage v-if="detail.failure" :failure="detail.failure" />

  <p v-if="detail.loading" class="loading" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <template v-if="detail.review">
    <WorkflowSteps :status="detail.review.status" />
    <ReviewHeader :review="detail.review" />

    <div ref="message" class="notice" :role="justApproved ? 'status' : 'note'" tabindex="-1">
      {{ t(notice) }}
    </div>

    <section v-if="detail.review.approval" class="panel">
      <DetailList :title="t('approval.decision')" :rows="approvalRows" />
    </section>
    <ReportPanel
      v-if="detail.review.approval"
      :key="detail.review.reviewId"
      :review-id="detail.review.reviewId"
    />

    <section class="panel groups">
      <DetailList :title="t('approval.assignment')" :rows="assignmentRows" />
      <DetailList :title="t('assignment.agreementInformation')" :rows="agreementRows" />
    </section>

    <ApprovalSummary :review="detail.review" />

    <section v-if="eligible" class="panel" aria-labelledby="approve-heading">
      <h2 id="approve-heading">{{ t('approval.approveTitle') }}</h2>
      <p :id="hint">{{ t('approval.permanent') }}</p>
      <label class="confirm">
        <input v-model="confirmed" type="checkbox" :disabled="detail.saving" />
        {{ t('approval.confirmation') }}
      </label>
      <div class="buttons">
        <button
          type="button"
          class="primary"
          :disabled="!confirmed || detail.saving"
          :aria-describedby="hint"
          @click="ask"
        >
          {{ t('approval.approve') }}
        </button>
      </div>
    </section>

    <FailureMessage v-if="detail.saveFailure" :failure="detail.saveFailure" />

    <div class="buttons">
      <button type="button" @click="router.push({ name: 'home' })">
        {{ t('assignment.back') }}
      </button>
      <button type="button" @click="router.push({ name: 'gaps', params: { reviewId } })">
        {{ t('approval.back') }}
      </button>
      <button v-if="detail.saveFailure" type="button" @click="reload">
        {{ t('requirements.reload') }}
      </button>
      <ScreenButton
        v-if="WORKFLOW[detail.review.status].screen !== 'approval'"
        :screen="WORKFLOW[detail.review.status].screen"
        :review-id="detail.review.reviewId"
      >
        {{ t(`nextAction.${detail.review.status}`) }}
      </ScreenButton>
    </div>
  </template>

  <div v-else-if="detail.failure" class="buttons">
    <button type="button" @click="router.push({ name: 'home' })">{{ t('assignment.back') }}</button>
    <button v-if="detail.failure.key !== 'M03'" type="button" class="primary" @click="reload">
      {{ t('dashboard.retry') }}
    </button>
  </div>

  <ModalDialog
    v-if="asking && detail.review?.latestRun"
    :title="t('approval.approveTitle')"
    :locked="detail.saving"
    @close="asking = false"
  >
    <p>{{ t('approval.dialogText') }}</p>
    <ul>
      <li>
        {{ t('assignment.client') }}: <b>{{ detail.review.assignment.clientRef }}</b>
      </li>
      <li>
        {{ t('assignment.project') }}:
        <b>{{ localize(detail.review.assignment.projectName, locale) }}</b>
      </li>
      <li>
        {{ t('dashboard.employee') }}:
        <b>{{ localize(detail.review.assignment.employeeName, locale) }}</b>
      </li>
      <li>
        {{ t('assignment.deviceId') }}: <b>{{ detail.review.assignment.deviceRef }}</b>
      </li>
      <li>
        {{ t('assignment.version') }}: <b>{{ detail.review.policy.version }}</b>
      </li>
      <li>
        {{ t('dashboard.passed') }}:
        <b>
          {{ detail.review.latestRun.passedCount }}/{{ detail.review.latestRun.requiredCount }}
        </b>
      </li>
    </ul>
    <p class="warning">{{ t('approval.permanent') }}</p>
    <div class="buttons">
      <button type="button" :disabled="detail.saving" @click="asking = false">
        {{ t('requirements.cancel') }}
      </button>
      <button type="button" class="primary" :disabled="detail.saving" @click="approve">
        {{ t(detail.saving ? 'approval.approving' : 'approval.approve') }}
      </button>
    </div>
  </ModalDialog>
</template>

<style scoped>
.notice:focus {
  outline: none;
}

.panel {
  margin-top: 18px;
}

.groups {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px 34px;
}

.confirm {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.confirm input {
  flex: none;
  width: 20px;
  height: 20px;
  margin: 1px 0 0;
}

ul {
  margin: 12px 0;
  padding-left: 22px;
}

.warning {
  padding: 11px 14px;
  border-radius: 5px;
  background: var(--warn-bg);
  color: var(--warn-text);
}

@media (max-width: 900px) {
  .groups {
    grid-template-columns: 1fr;
  }
}
</style>
