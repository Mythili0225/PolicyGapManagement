<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import AssessmentSummary from '@/components/AssessmentSummary.vue'
import DetailList from '@/components/DetailList.vue'
import DeviceSettingsTable, { type Row } from '@/components/DeviceSettingsTable.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import ReviewHeader from '@/components/ReviewHeader.vue'
import ScreenButton from '@/components/ScreenButton.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import { useSessionStore } from '@/stores/session'
import type { ControlCode } from '@/types/reviewDetail'
import { type Draft, isValidObservation, TARGETS } from '@/utils/controls'
import { formatJst, fromJstInput, toJstInput } from '@/utils/dateTime'
import { WORKFLOW } from '@/utils/workflow'

/** S05. The officer enters the settings IT reported. The server compares them with the requirements. */
const props = defineProps<{ reviewId: string }>()

const MAX_SOURCE_LENGTH = 120

const { t } = useI18n()
const router = useRouter()
const session = useSessionStore()
const detail = useReviewDetailStore()

const source = ref('')
const observedAt = ref('')
const values = ref({} as Draft)
/** Messages appear after the first attempt to save, and for a draft that is opened again. */
const checked = ref(false)
const confirming = ref(false)
const justSaved = ref(false)
const form = useTemplateRef('form')
const message = useTemplateRef('message')

watch(
  () => props.reviewId,
  (reviewId) => {
    justSaved.value = false
    confirming.value = false
    return detail.load(reviewId)
  },
  { immediate: true },
)

// A newly read or saved review replaces whatever was entered.
watch(
  () => detail.review,
  (review) => {
    const recorded = new Map(review?.settings.map((setting) => [setting.controlCode, setting]))
    const [first] = recorded.values()
    source.value = first?.source ?? ''
    observedAt.value = first?.observedAt ? toJstInput(first.observedAt) : ''
    values.value = Object.fromEntries(
      review?.policy.rules.map(({ controlCode }) => [
        controlCode,
        recorded.get(controlCode)?.observedValue ?? '',
      ]) ?? [],
    ) as Draft
    checked.value = review?.status === 'EVIDENCE_NEEDED'
  },
  { immediate: true },
)

const rules = computed(() => detail.review?.policy.rules ?? [])
const editable = computed(
  () => detail.review?.status === 'READY_TO_ASSESS' || detail.review?.status === 'EVIDENCE_NEEDED',
)

const sourceProblem = computed(() => {
  if (!source.value.trim()) return 'device.sourceMissing'
  return source.value.trim().length > MAX_SOURCE_LENGTH ? 'device.sourceLength' : null
})
const timeProblem = computed(() => {
  if (!observedAt.value) return 'device.timeMissing'
  return Date.parse(fromJstInput(observedAt.value)) > Date.now() ? 'device.timeFuture' : null
})
const openControls = computed(() =>
  rules.value
    .map((rule) => rule.controlCode)
    .filter((code) => !isValidObservation(code, values.value[code])),
)
const complete = computed(
  () => !sourceProblem.value && !timeProblem.value && openControls.value.length === 0,
)
/** The backend refuses these even in a draft. */
const refused = computed(
  () => sourceProblem.value === 'device.sourceLength' || timeProblem.value === 'device.timeFuture',
)

const rejected = computed(() => detail.saveFailure?.fields ?? [])
const isRejected = (field: string) => rejected.value.includes(field)
const invalidControls = computed(() =>
  rules.value
    .map((rule) => rule.controlCode)
    .filter(
      (code) =>
        (checked.value && openControls.value.includes(code)) || rejected.value.includes(code),
    ),
)

/** What the backend rejected, in the words of this screen. */
const rejectedNames = computed(() =>
  rejected.value
    .map((field) => {
      if (field in TARGETS) return t(`control.${field}`)
      if (field === 'source' || field === 'observedAt') return t(`device.${field}`)
      return t('assignment.version')
    })
    .join(t('requirements.separator')),
)

const rows = computed(() => {
  const run = detail.review?.latestRun
  return Object.fromEntries(
    rules.value.map(({ controlCode }) => {
      const finding = run?.findings.find((entry) => entry.controlCode === controlCode)
      const recorded = detail.review?.settings.find((entry) => entry.controlCode === controlCode)
      const initial = recorded?.observedValue ?? null
      // Without its source and time, no value counts as verified.
      const known =
        !sourceProblem.value && !timeProblem.value && !openControls.value.includes(controlCode)
      return [
        controlCode,
        {
          value: finding?.effectiveValue ?? initial,
          initial: finding && initial !== finding.effectiveValue ? initial : null,
          outcome: finding?.outcome ?? (editable.value && !known ? 'UNVERIFIED' : null),
        },
      ]
    }),
  ) as Record<ControlCode, Row>
})

const count = (outcome: Row['outcome']) =>
  Object.values(rows.value).filter((row) => row.outcome === outcome).length

const report = computed(() => {
  const [first] = detail.review?.settings ?? []
  const run = detail.review?.latestRun
  return [
    { label: t('device.source'), value: first?.source ?? '—' },
    {
      label: t('device.observedAt'),
      value: first?.observedAt ? formatJst(new Date(first.observedAt)) : '—',
    },
    ...(run ? [{ label: t('device.assessedAt'), value: formatJst(new Date(run.assessedAt)) }] : []),
  ]
})

const notice = computed(() => {
  const status = detail.review?.status
  if (status === 'REVIEW_REQUIREMENTS') return 'device.unconfirmed'
  if (status === 'APPROVED') return 'assignment.readOnly'
  if (justSaved.value) {
    if (status === 'EVIDENCE_NEEDED') return 'device.draftSaved'
    return count('GAP') ? 'device.gapsFound' : 'device.allPassed'
  }
  if (status === 'EVIDENCE_NEEDED') return 'device.draft'
  return editable.value ? 'device.guidance' : 'device.final'
})

function enteredValue(code: ControlCode) {
  const value = values.value[code]
  return TARGETS[code] ? t(`target.${value}`) : t('requirements.minutes', { minutes: value })
}

async function focusFirstProblem() {
  await nextTick()
  form.value?.querySelector<HTMLElement>('[aria-invalid=true]')?.focus()
}

async function submit() {
  if (!editable.value || detail.saving) return
  checked.value = true
  detail.saveFailure = null
  if (complete.value) confirming.value = true
  else await focusFirstProblem()
}

async function saveDraft() {
  checked.value = true
  detail.saveFailure = null
  if (refused.value) await focusFirstProblem()
  else await save()
}

async function save() {
  justSaved.value = await detail.assess({
    source: source.value.trim(),
    observedAt: observedAt.value,
    values: values.value,
  })
  confirming.value = false
  if (!justSaved.value) return
  await nextTick()
  // The result replaces the form, and an incomplete draft continues with the first missing value.
  if (editable.value) await focusFirstProblem()
  else message.value?.focus()
}

function back() {
  return router.push({ name: 'requirements', params: { reviewId: props.reviewId } })
}
</script>

<template>
  <h1>{{ t('device.title') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <FailureMessage v-if="detail.failure" :failure="detail.failure" />

  <p v-if="detail.loading" class="loading" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <form v-if="detail.review" ref="form" novalidate @submit.prevent="submit">
    <WorkflowSteps :status="detail.review.status" />
    <ReviewHeader :review="detail.review" />

    <div ref="message" class="notice" :role="justSaved ? 'status' : 'note'" tabindex="-1">
      {{ t(notice, { count: count('GAP') }) }}
    </div>

    <AssessmentSummary
      v-if="editable || detail.review.latestRun"
      :total="rules.length"
      :passed="detail.review.latestRun ? count('PASS') : null"
      :gaps="detail.review.latestRun ? count('GAP') : null"
      :unverified="count('UNVERIFIED')"
    />

    <fieldset v-if="editable" class="panel report" :disabled="detail.saving">
      <legend class="sr-only">{{ t('device.report') }}</legend>
      <h2 aria-hidden="true">{{ t('device.report') }}</h2>
      <div class="fields">
        <label>
          {{ t('device.source') }}
          <input
            v-model="source"
            type="text"
            autocomplete="off"
            :maxlength="MAX_SOURCE_LENGTH"
            :placeholder="t('device.sourceExample')"
            :aria-invalid="(checked && !!sourceProblem) || isRejected('source') || undefined"
            aria-describedby="source-error"
          />
          <small id="source-error" class="error">
            {{ checked && sourceProblem ? t(sourceProblem, { max: MAX_SOURCE_LENGTH }) : '' }}
          </small>
        </label>
        <label>
          {{ t('device.observedAtInput') }}
          <input
            v-model="observedAt"
            type="datetime-local"
            :max="toJstInput(new Date().toISOString())"
            :aria-invalid="(checked && !!timeProblem) || isRejected('observedAt') || undefined"
            aria-describedby="time-error"
          />
          <small id="time-error" class="error">
            {{ checked && timeProblem ? t(timeProblem) : '' }}
          </small>
        </label>
      </div>
    </fieldset>
    <section v-else-if="detail.review.settings.length" class="panel report">
      <DetailList :title="t('device.report')" :rows="report" />
    </section>

    <fieldset class="panel settings" :disabled="detail.saving">
      <legend class="sr-only">{{ t('device.heading') }}</legend>
      <div class="heading">
        <h2 id="settings-heading">{{ t('device.heading') }}</h2>
        <small>{{ t('assignment.version') }}: {{ detail.review.policy.version }}</small>
      </div>
      <DeviceSettingsTable
        v-model="values"
        :rules="rules"
        :rows="rows"
        :editable="editable"
        :invalid="invalidControls"
      />
    </fieldset>

    <p v-if="editable && checked && !complete && !detail.saveFailure" class="error" role="alert">
      {{ t(refused ? 'device.correct' : 'device.incomplete') }}
    </p>
    <template v-if="detail.saveFailure">
      <FailureMessage :failure="detail.saveFailure" />
      <p v-if="rejectedNames" class="error">
        {{ t('requirements.rejected', { names: rejectedNames }) }}
      </p>
    </template>

    <div class="buttons">
      <button type="button" @click="back">{{ t('device.back') }}</button>
      <button v-if="detail.saveFailure" type="button" @click="detail.load(reviewId)">
        {{ t('requirements.reload') }}
      </button>
      <template v-if="editable">
        <button type="button" :disabled="complete || detail.saving" @click="saveDraft">
          {{ t(detail.saving && !confirming ? 'device.saving' : 'device.saveDraft') }}
        </button>
        <button type="submit" class="primary" :disabled="detail.saving">
          {{ t('device.run') }}
        </button>
      </template>
      <ScreenButton
        v-else-if="detail.review.status !== 'REVIEW_REQUIREMENTS'"
        :screen="WORKFLOW[detail.review.status].screen"
        :review-id="detail.review.reviewId"
      >
        {{ t(`nextAction.${detail.review.status}`) }}
      </ScreenButton>
    </div>
  </form>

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

  <ModalDialog
    v-if="confirming && detail.review"
    :title="t('device.dialogTitle')"
    :locked="detail.saving"
    @close="confirming = false"
  >
    <p>{{ t('device.dialogText', { device: detail.review.assignment.deviceRef }) }}</p>
    <ul>
      <li>
        {{ t('device.source') }}: <b>{{ source.trim() }}</b>
      </li>
      <li>
        {{ t('device.observedAt') }}: <b>{{ formatJst(new Date(fromJstInput(observedAt))) }}</b>
      </li>
      <li v-for="{ controlCode } in rules" :key="controlCode">
        {{ t(`control.${controlCode}`) }}: <b>{{ enteredValue(controlCode) }}</b>
      </li>
    </ul>
    <p class="warning">{{ t('device.dialogWarning') }}</p>
    <div class="buttons">
      <button type="button" :disabled="detail.saving" @click="confirming = false">
        {{ t('requirements.cancel') }}
      </button>
      <button type="button" class="primary" :disabled="detail.saving" @click="save">
        {{ t(detail.saving ? 'device.running' : 'device.run') }}
      </button>
    </div>
  </ModalDialog>
</template>

<style scoped>
fieldset {
  min-width: 0;
  margin: 0;
}

.notice:focus {
  outline: none;
}

.fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 20px;
  margin-top: 8px;
}

.fields input {
  display: block;
  margin-top: 6px;
  font-weight: 400;
}

.settings {
  margin-top: 18px;
  padding: 0;
  overflow: hidden;
}

.heading {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 4px 12px;
  padding: 18px 19px 14px;
}

.error {
  margin-top: 8px;
  color: var(--bad-text);
}

label .error {
  margin-top: 4px;
  font-weight: 400;
}

ul {
  margin: 12px 0;
  padding-left: 22px;
}

li b {
  overflow-wrap: anywhere;
}

.warning {
  padding: 11px 14px;
  border-radius: 5px;
  background: var(--warn-bg);
  color: var(--warn-text);
}

@media (max-width: 760px) {
  .fields {
    grid-template-columns: 1fr;
  }
}
</style>
