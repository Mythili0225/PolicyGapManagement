<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import AssessmentSummary from '@/components/AssessmentSummary.vue'
import CorrectionDetails from '@/components/CorrectionDetails.vue'
import CorrectionForm from '@/components/CorrectionForm.vue'
import DataTable from '@/components/DataTable.vue'
import EvidencePanel from '@/components/EvidencePanel.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import ReviewHeader from '@/components/ReviewHeader.vue'
import ScreenButton from '@/components/ScreenButton.vue'
import SimulationPanel from '@/components/SimulationPanel.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import { useSessionStore } from '@/stores/session'
import type { CorrectionInput, Scenario } from '@/types/reviewDetail'
import { useControlValue } from '@/utils/controlValue'
import { formatDate, formatJst } from '@/utils/dateTime'
import { reportsOf } from '@/utils/evidence'
import { WORKFLOW } from '@/utils/workflow'

/** S06. One correction request for all gaps, and the IT responses to it. */
const props = defineProps<{ reviewId: string }>()

const { t } = useI18n()
const router = useRouter()
const session = useSessionStore()
const detail = useReviewDetailStore()
const { show, required } = useControlValue()

/** The complete form, while the officer confirms it. */
const order = ref<CorrectionInput | null>(null)
const justSaved = ref(false)
/** S07 is a dialog on this screen. */
const verifying = ref(false)
const message = useTemplateRef('message')

watch(
  () => props.reviewId,
  (reviewId) => {
    order.value = null
    justSaved.value = false
    verifying.value = false
    return detail.load(reviewId)
  },
  { immediate: true },
)

const status = computed(() => detail.review?.status)
const run = computed(() => detail.review?.latestRun ?? null)
const request = computed(() => detail.review?.request ?? null)
/** After a recheck, the request still belongs to the run before it. */
const isPrevious = computed(() => request.value?.runId !== run.value?.runId)

const gaps = computed(
  () =>
    detail.review?.policy.rules.flatMap((rule) => {
      const finding = run.value?.findings.find((entry) => entry.controlCode === rule.controlCode)
      return finding?.outcome === 'GAP' ? [{ rule, value: finding.effectiveValue }] : []
    }) ?? [],
)

const reports = computed(() => (detail.review ? reportsOf(detail.review) : []))

const notice = computed(() => {
  switch (status.value) {
    case 'GAPS_FOUND':
      return request.value ? 'gaps.recheck' : 'gaps.guidance'
    case 'IN_PROGRESS':
      if (request.value?.history[0]?.decision === 'RETURNED') return 'gaps.returned'
      return justSaved.value ? 'gaps.requested' : 'gaps.waiting'
    case 'REVIEW_EVIDENCE':
      return justSaved.value ? 'gaps.responded' : 'gaps.review'
    case 'READY_FOR_APPROVAL':
      return request.value ? 'gaps.passed' : 'gaps.resolved'
    case 'APPROVED':
      return 'assignment.readOnly'
    default:
      return 'gaps.assessFirst'
  }
})

/** What the backend rejected, in the words of this screen. */
const rejected = computed(() => detail.saveFailure?.fields ?? [])
const rejectedNames = computed(() =>
  rejected.value
    .map((field) => {
      if (field === 'dueDate' || field === 'instructions' || field === 'scenario')
        return t(`gaps.${field}`)
      return t(field === 'ownerTeam' ? 'gaps.owner' : 'gaps.outstanding')
    })
    .join(t('requirements.separator')),
)

function confirm(input: CorrectionInput) {
  detail.saveFailure = null
  order.value = input
}

async function create() {
  if (!order.value) return
  const saved = await detail.correct(order.value)
  order.value = null
  await showResult(saved)
}

async function simulate(scenario: Scenario) {
  await showResult(await detail.simulate(scenario))
}

function verify() {
  detail.saveFailure = null
  verifying.value = true
}

function decided() {
  verifying.value = false
  return showResult(true)
}

async function showResult(saved: boolean) {
  justSaved.value = saved
  if (!saved) return
  await nextTick()
  message.value?.focus()
}
</script>

<template>
  <h1>{{ t('gaps.title') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <FailureMessage v-if="detail.failure" :failure="detail.failure" />

  <p v-if="detail.loading" class="loading" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <template v-if="detail.review">
    <WorkflowSteps :status="detail.review.status" />
    <ReviewHeader :review="detail.review" />

    <div ref="message" class="notice" :role="justSaved ? 'status' : 'note'" tabindex="-1">
      {{ t(notice) }}
    </div>

    <template v-if="run">
      <AssessmentSummary
        :total="run.requiredCount"
        :passed="run.passedCount"
        :gaps="gaps.length"
        :unverified="0"
      />

      <section class="panel table">
        <div class="heading">
          <h2>{{ t('gaps.outstanding') }}</h2>
          <small>{{ t('assignment.version') }}: {{ detail.review.policy.version }}</small>
        </div>
        <p v-if="!gaps.length" class="empty">{{ t('gaps.none') }}</p>
        <DataTable
          v-else
          :label="t('gaps.outstanding')"
          :columns="[
            t('requirements.control'),
            t('requirements.target'),
            t('gaps.recorded'),
            t('device.result'),
          ]"
        >
          <tr v-for="{ rule, value } in gaps" :key="rule.controlCode">
            <th scope="row">
              {{ t(`control.${rule.controlCode}`) }}
              <small>{{ rule.clause }}</small>
            </th>
            <td class="value">{{ required(rule) }}</td>
            <td class="value">{{ show(rule.controlCode, value) }}</td>
            <td>
              <span class="pill bad">{{ t('outcome.GAP') }}</span>
            </td>
          </tr>
        </DataTable>
      </section>
    </template>

    <CorrectionForm
      v-if="status === 'GAPS_FOUND'"
      :disabled="detail.saving"
      :rejected="rejected"
      @submit="confirm"
    />

    <CorrectionDetails v-if="request" :request="request" :previous="isPrevious" />

    <section v-if="reports.length" class="panel table">
      <div class="heading">
        <h2>{{ t('gaps.evidence', { version: request?.history[0]?.version }) }}</h2>
        <span class="pill warn">{{ t('gaps.simulated') }}</span>
        <small>
          {{ t('gaps.available', { count: reports.length, total: request?.items.length }) }}
        </small>
      </div>
      <DataTable
        :label="t('gaps.evidence', { version: request?.history[0]?.version })"
        :columns="[
          t('gaps.evidenceId'),
          t('requirements.control'),
          t('requirements.target'),
          t('gaps.recorded'),
          t('gaps.observed'),
          t('assignment.deviceId'),
          t('gaps.testedAt'),
        ]"
      >
        <tr v-for="report in reports" :key="report.evidenceId">
          <th scope="row">EV-{{ report.evidenceId }}</th>
          <td>{{ t(`control.${report.controlCode}`) }}</td>
          <td class="value">{{ required(report.rule) }}</td>
          <td>{{ show(report.controlCode, report.before) }}</td>
          <td>{{ show(report.controlCode, report.observedValue) }}</td>
          <td>
            {{ report.deviceRef }}
            <span v-if="report.wrongDevice" class="pill bad">{{ t('evidence.mismatch') }}</span>
          </td>
          <td class="test">
            {{ formatJst(new Date(report.testedAt)) }}
            <small>{{ t('gaps.tester') }}: {{ report.tester }}</small>
          </td>
        </tr>
      </DataTable>
      <div v-if="status !== 'REVIEW_EVIDENCE'" class="more">
        <button type="button" @click="verify">{{ t('evidence.view') }}</button>
      </div>
    </section>

    <template v-if="detail.saveFailure && !verifying">
      <FailureMessage :failure="detail.saveFailure" />
      <p v-if="rejectedNames" class="error">
        {{ t('requirements.rejected', { names: rejectedNames }) }}
      </p>
    </template>

    <SimulationPanel
      v-if="status === 'IN_PROGRESS' && request?.scenarios.length"
      :key="request.correctionId"
      :scenarios="request.scenarios"
      :saving="detail.saving"
      @simulate="simulate"
    />

    <div class="buttons">
      <button type="button" @click="router.push({ name: 'home' })">
        {{ t('assignment.back') }}
      </button>
      <button type="button" @click="router.push({ name: 'devices', params: { reviewId } })">
        {{ t('gaps.back') }}
      </button>
      <button v-if="detail.saveFailure" type="button" @click="detail.load(reviewId)">
        {{ t('requirements.reload') }}
      </button>
      <button v-if="status === 'REVIEW_EVIDENCE'" type="button" class="primary" @click="verify">
        {{ t('gaps.verify') }}
      </button>
      <ScreenButton
        v-else-if="WORKFLOW[detail.review.status].screen !== 'gaps'"
        :screen="WORKFLOW[detail.review.status].screen"
        :review-id="detail.review.reviewId"
      >
        {{ t(`nextAction.${detail.review.status}`) }}
      </ScreenButton>
    </div>
  </template>

  <div v-else-if="detail.failure" class="buttons">
    <button type="button" @click="router.push({ name: 'home' })">{{ t('assignment.back') }}</button>
    <button
      v-if="detail.failure.key !== 'M03'"
      type="button"
      class="primary"
      @click="detail.load(reviewId)"
    >
      {{ t('dashboard.retry') }}
    </button>
  </div>

  <EvidencePanel
    v-if="verifying && detail.review?.request?.history.length"
    :review="detail.review"
    @close="verifying = false"
    @decided="decided"
  />

  <ModalDialog
    v-if="order && detail.review"
    :title="t('gaps.create')"
    :locked="detail.saving"
    @close="order = null"
  >
    <p>{{ t('gaps.dialogText', { device: detail.review.assignment.deviceRef }) }}</p>
    <ul>
      <li v-for="{ rule } in gaps" :key="rule.controlCode">
        {{ t(`control.${rule.controlCode}`) }}: <b>{{ required(rule) }}</b>
      </li>
    </ul>
    <p>
      {{ t('gaps.owner') }}: <b>{{ t('gaps.ownerIT') }}</b>
      <br />
      {{ t('gaps.dueDate') }}: <b>{{ formatDate(order.dueDate) }}</b>
    </p>
    <p class="text">{{ order.instructions }}</p>
    <p class="warning">{{ t('gaps.dialogWarning') }}</p>
    <div class="buttons">
      <button type="button" :disabled="detail.saving" @click="order = null">
        {{ t('requirements.cancel') }}
      </button>
      <button type="button" class="primary" :disabled="detail.saving" @click="create">
        {{ t(detail.saving ? 'gaps.creating' : 'gaps.create') }}
      </button>
    </div>
  </ModalDialog>
</template>

<style scoped>
.notice:focus {
  outline: none;
}

.table {
  margin-top: 18px;
  padding: 0;
  overflow: hidden;
}

.heading {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding: 18px 19px 14px;
}

.heading small {
  margin-left: auto;
}

.empty {
  margin: 0;
  padding: 0 19px 18px;
}

.test {
  min-width: 220px;
}

.more {
  padding: 14px 19px;
}

.error {
  color: var(--bad-text);
}

ul {
  margin: 12px 0;
  padding-left: 22px;
}

.text {
  max-height: 30vh;
  overflow: auto;
  color: inherit;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.warning {
  padding: 11px 14px;
  border-radius: 5px;
  background: var(--warn-bg);
  color: var(--warn-text);
}
</style>
