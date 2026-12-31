<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import AgreementViewer from '@/components/AgreementViewer.vue'
import DetailList from '@/components/DetailList.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import RequirementsTable from '@/components/RequirementsTable.vue'
import ReviewHeader from '@/components/ReviewHeader.vue'
import ScreenButton from '@/components/ScreenButton.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import { useSessionStore } from '@/stores/session'
import type { ControlCode } from '@/types/reviewDetail'
import { type Draft, isValidTarget, TARGETS } from '@/utils/controls'
import { formatDate, formatJst } from '@/utils/dateTime'
import { WORKFLOW } from '@/utils/workflow'

/** S04. The officer reads the agreement, corrects draft rules if needed, and confirms all five. */
const props = defineProps<{ reviewId: string }>()

const { t } = useI18n()
const router = useRouter()
const session = useSessionStore()
const detail = useReviewDetailStore()

const draft = ref({} as Draft)
const assignmentVerified = ref(false)
const requirementsReviewed = ref(false)
/** Messages appear after the first attempt to confirm. */
const checked = ref(false)
const dialog = ref<'agreement' | 'confirm' | null>(null)
const justConfirmed = ref(false)
const form = useTemplateRef('form')

watch(
  () => props.reviewId,
  (reviewId) => {
    justConfirmed.value = false
    dialog.value = null
    return detail.load(reviewId)
  },
  { immediate: true },
)

// A newly read review replaces whatever was entered for the previous one.
watch(
  () => detail.review,
  (review) => {
    draft.value = Object.fromEntries(
      review?.policy.rules.map((rule) => [rule.controlCode, rule.targetValue]) ?? [],
    ) as Draft
    assignmentVerified.value = false
    requirementsReviewed.value = false
    checked.value = false
  },
  { immediate: true },
)

const open = computed(() => detail.review?.status === 'REVIEW_REQUIREMENTS')
const editable = computed(() => open.value && !detail.review?.policy.frozen)
const rules = computed(() => detail.review?.policy.rules ?? [])

const invalid = computed(() => {
  const entered = rules.value
    .map((rule) => rule.controlCode)
    .filter((code) => checked.value && !isValidTarget(code, draft.value[code]))
  const rejected = (detail.saveFailure?.fields ?? []).filter((field) => field in TARGETS)
  return [...new Set([...entered, ...rejected])] as ControlCode[]
})

/** What the backend rejected, in the words of this screen. */
const rejectedNames = computed(() =>
  (detail.saveFailure?.fields ?? [])
    .map((field) => {
      if (field in TARGETS) return t(`control.${field}`)
      if (field === 'version' || field === 'effectiveDate') return t(`assignment.${field}`)
      return t('requirements.acknowledgement')
    })
    .filter((name, index, all) => all.indexOf(name) === index)
    .join(t('requirements.separator')),
)

const agreement = computed(() => {
  if (!detail.review) return []
  const { policy, confirmed, confirmedAt } = detail.review
  return [
    { label: t('assignment.version'), value: policy.version },
    { label: t('assignment.effectiveDate'), value: formatDate(policy.effectiveDate) },
    {
      label: t('assignment.confirmation'),
      value: t(confirmed ? 'requirements.confirmed' : 'requirements.unconfirmed'),
    },
    ...(confirmedAt
      ? [{ label: t('requirements.confirmedAt'), value: formatJst(new Date(confirmedAt)) }]
      : []),
  ]
})

const notice = computed(() => {
  if (detail.review?.status === 'APPROVED') return 'assignment.readOnly'
  if (!open.value) return 'requirements.final'
  return editable.value ? 'requirements.guidance' : 'requirements.frozen'
})

function show(code: ControlCode, value: string | number) {
  return TARGETS[code] ? t(`target.${value}`) : t('requirements.minutes', { minutes: value })
}

/** The five values as they will be saved, with the previous one if the officer changed it. */
const changes = computed(() =>
  rules.value.map(({ controlCode, targetValue }) => ({
    code: controlCode,
    value: show(controlCode, draft.value[controlCode]),
    before:
      String(draft.value[controlCode]) === targetValue ? null : show(controlCode, targetValue),
  })),
)

async function review() {
  if (!open.value) return
  checked.value = true
  detail.saveFailure = null
  await nextTick()
  const problem = form.value?.querySelector<HTMLElement>('[aria-invalid=true]')
  if (problem) problem.focus()
  else dialog.value = 'confirm'
}

async function confirm() {
  justConfirmed.value = await detail.confirm({
    targets: draft.value,
    assignmentVerified: assignmentVerified.value,
    requirementsReviewed: requirementsReviewed.value,
  })
  dialog.value = null
}

function back() {
  return router.push({ name: 'projects', params: { reviewId: props.reviewId } })
}
</script>

<template>
  <h1>{{ t('menu.requirements') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <FailureMessage v-if="detail.failure" :failure="detail.failure" />

  <p v-if="detail.loading" class="loading" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <form v-if="detail.review" ref="form" novalidate @submit.prevent="review">
    <WorkflowSteps :status="detail.review.status" />
    <ReviewHeader :review="detail.review" />

    <div v-if="justConfirmed" class="notice" role="status">{{ t('requirements.success') }}</div>
    <div v-else class="notice" role="note">{{ t(notice) }}</div>

    <section class="panel agreement">
      <DetailList :title="t('assignment.agreementInformation')" :rows="agreement" />
      <button type="button" @click="dialog = 'agreement'">
        {{ t('requirements.viewAgreement') }}
      </button>
    </section>

    <section class="panel rules">
      <h2 id="requirements-heading">{{ t('requirements.heading') }}</h2>
      <RequirementsTable v-model="draft" :rules="rules" :editable="editable" :invalid="invalid" />
    </section>

    <fieldset v-if="open" class="panel" :disabled="detail.saving">
      <legend class="sr-only">{{ t('requirements.acknowledgement') }}</legend>
      <h2 aria-hidden="true">{{ t('requirements.acknowledgement') }}</h2>
      <label class="check">
        <input
          v-model="assignmentVerified"
          type="checkbox"
          :aria-invalid="(checked && !assignmentVerified) || undefined"
        />
        {{ t('requirements.assignmentVerified') }}
      </label>
      <label class="check">
        <input
          v-model="requirementsReviewed"
          type="checkbox"
          :aria-invalid="(checked && !requirementsReviewed) || undefined"
        />
        {{ t('requirements.requirementsReviewed') }}
      </label>
      <small
        v-if="checked && !(assignmentVerified && requirementsReviewed)"
        class="error"
        role="alert"
      >
        {{ t('requirements.acknowledge') }}
      </small>
    </fieldset>

    <template v-if="detail.saveFailure">
      <FailureMessage :failure="detail.saveFailure" />
      <p v-if="rejectedNames" class="error">
        {{ t('requirements.rejected', { names: rejectedNames }) }}
      </p>
    </template>

    <div class="buttons">
      <button type="button" @click="back">{{ t('requirements.back') }}</button>
      <button v-if="detail.saveFailure" type="button" @click="detail.load(reviewId)">
        {{ t('requirements.reload') }}
      </button>
      <button v-if="open" type="submit" class="primary" :disabled="detail.saving">
        {{ t('requirements.confirm') }}
      </button>
      <ScreenButton
        v-else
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

  <AgreementViewer
    v-if="dialog === 'agreement' && detail.review"
    :review-id="detail.review.reviewId"
    :version="detail.review.policy.version"
    @close="dialog = null"
  />

  <ModalDialog
    v-if="dialog === 'confirm' && detail.review"
    :title="t('requirements.dialogTitle')"
    :locked="detail.saving"
    @close="dialog = null"
  >
    <p>{{ t('requirements.dialogText', { version: detail.review.policy.version }) }}</p>
    <ul>
      <li v-for="change in changes" :key="change.code">
        {{ t(`control.${change.code}`) }}: <b>{{ change.value }}</b>
        <span v-if="change.before">
          {{ t('requirements.previously', { value: change.before }) }}
        </span>
      </li>
    </ul>
    <p class="warning">{{ t('requirements.dialogWarning') }}</p>
    <div class="buttons">
      <button type="button" :disabled="detail.saving" @click="dialog = null">
        {{ t('requirements.cancel') }}
      </button>
      <button type="button" class="primary" :disabled="detail.saving" @click="confirm">
        {{ t(detail.saving ? 'requirements.saving' : 'requirements.confirm') }}
      </button>
    </div>
  </ModalDialog>
</template>

<style scoped>
.agreement {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 15px;
}

.agreement > .group {
  flex: 1;
  min-width: min(300px, 100%);
  max-width: 620px;
}

.rules {
  margin: 18px 0;
  padding: 0;
  overflow: hidden;
}

.rules h2 {
  padding: 18px 19px 14px;
}

fieldset {
  min-width: 0;
  margin: 0;
}

.check {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  margin: 12px 0 0;
  cursor: pointer;
}

.check input {
  flex: none;
  width: 18px;
  height: 18px;
  margin: 2px 0 0;
  accent-color: var(--green);
}

.check input[aria-invalid='true'] {
  outline: 2px solid var(--bad-text);
}

.error {
  margin-top: 8px;
  color: var(--bad-text);
}

ul {
  margin: 12px 0;
  padding-left: 22px;
}

li span {
  margin-left: 4px;
  color: var(--muted);
}

.warning {
  padding: 11px 14px;
  border-radius: 5px;
  background: var(--warn-bg);
  color: var(--warn-text);
}
</style>
