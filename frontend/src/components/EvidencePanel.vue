<script setup lang="ts">
import { computed, nextTick, ref, useId, useTemplateRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'

import DataTable from '@/components/DataTable.vue'
import EvidenceReport from '@/components/EvidenceReport.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import ReturnForm from '@/components/ReturnForm.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import type { ReviewDetail } from '@/types/reviewDetail'
import { useControlValue } from '@/utils/controlValue'
import { reportsOf, reviewState } from '@/utils/evidence'

/** S07. The reports of the latest IT response, and the decision on them. Read-only once it is decided. */
const props = defineProps<{ review: ReviewDetail }>()
const emit = defineEmits<{ close: []; decided: [] }>()

const { t } = useI18n()
const { show, required } = useControlValue()
const detail = useReviewDetailStore()
const hint = useId()

const openId = ref<number | null>(null)
/** Whether the officer can see the PDF of the open report. */
const shown = ref(false)
const deciding = ref<'return' | 'accept' | null>(null)
const back = useTemplateRef('back')
const list = useTemplateRef('list')

const response = computed(() => props.review.request!.history[0]!)
const pending = computed(
  () => props.review.status === 'REVIEW_EVIDENCE' && response.value.decision === 'PENDING',
)
const reports = computed(() => reportsOf(props.review))
const open = computed(() => reports.value.find((report) => report.evidenceId === openId.value))
const reviewed = computed(() => reports.value.filter((report) => report.reviewedAt).length)
const wrong = computed(() => reports.value.filter((report) => report.wrongDevice))

/** Why accepting is impossible. The backend decides this again. */
const blocked = computed(() => {
  if (wrong.value.length)
    return t('evidence.mustReturn', {
      reports: wrong.value
        .map((report) => `EV-${report.evidenceId}`)
        .join(t('requirements.separator')),
    })
  if (reports.value.length !== props.review.request!.items.length) return t('evidence.incomplete')
  return reviewed.value < reports.value.length ? t('evidence.reviewAll') : null
})

// Opening is recorded once the report is on the screen, and never while another command runs.
watch([shown, () => detail.saving], () => {
  if (
    shown.value &&
    !detail.saving &&
    !detail.saveFailure &&
    pending.value &&
    !open.value?.openedAt
  )
    void detail.mark(openId.value!, 'OPEN')
})

async function view(evidenceId: number) {
  detail.saveFailure = null
  shown.value = false
  openId.value = evidenceId
  await nextTick()
  back.value?.focus()
}

async function leave() {
  const last = openId.value
  openId.value = null
  shown.value = false
  await nextTick()
  list.value?.querySelector<HTMLElement>(`[data-report="${last}"]`)?.focus()
}

function decide(decision: 'return' | 'accept') {
  detail.saveFailure = null
  deciding.value = decision
}

async function finish(save: Promise<boolean>) {
  const saved = await save
  deciding.value = null
  if (saved) emit('decided')
}
</script>

<template>
  <ModalDialog
    :title="open ? `EV-${open.evidenceId}` : t('evidence.title')"
    wide
    :locked="detail.saving"
    @close="emit('close')"
  >
    <template v-if="open">
      <button ref="back" type="button" class="link" @click="leave">
        <span aria-hidden="true">←</span> {{ t('evidence.back') }}
      </button>
      <EvidenceReport
        :key="open.evidenceId"
        :report="open"
        :review="review"
        @shown="shown = true"
      />
    </template>

    <div v-else ref="list">
      <p>{{ t(pending ? 'evidence.guidance' : 'evidence.readOnly') }}</p>
      <div class="progress">
        <b>{{ t('gaps.evidence', { version: response.version }) }}</b>
        <span class="pill warn">{{ t('gaps.simulated') }}</span>
        <span role="status">
          {{ t('evidence.progress', { count: reviewed, total: reports.length }) }}
        </span>
      </div>
      <p v-if="!reports.length" class="empty">{{ t('evidence.none') }}</p>
      <DataTable
        v-else
        :label="t('evidence.title')"
        :columns="[
          t('gaps.evidenceId'),
          t('requirements.control'),
          t('evidence.change'),
          t('assignment.deviceId'),
          t('evidence.state'),
          t('evidence.report'),
          t('evidence.reviewed'),
        ]"
      >
        <tr v-for="report in reports" :key="report.evidenceId">
          <th scope="row">EV-{{ report.evidenceId }}</th>
          <td>
            {{ t(`control.${report.controlCode}`) }}
            <small>{{ report.rule.clause }}: {{ required(report.rule) }}</small>
          </td>
          <td class="value">
            {{ show(report.controlCode, report.before) }} <span aria-hidden="true">→</span>
            {{ show(report.controlCode, report.observedValue) }}
          </td>
          <td>
            {{ report.deviceRef }}
            <span v-if="report.wrongDevice" class="pill bad">{{ t('evidence.mismatch') }}</span>
          </td>
          <td>
            <span class="pill" :class="reviewState(report).tone">
              {{ t(reviewState(report).key) }}
            </span>
          </td>
          <td>
            <button
              type="button"
              class="view"
              :data-report="report.evidenceId"
              :aria-label="`${t('evidence.view')} EV-${report.evidenceId}`"
              :disabled="detail.saving"
              @click="view(report.evidenceId)"
            >
              {{ t('evidence.view') }}
            </button>
          </td>
          <td class="mark" :data-label="t('evidence.reviewed')">
            <!-- The box changes only when the server has saved the mark. -->
            <input
              type="checkbox"
              :aria-label="`${t('evidence.reviewed')} EV-${report.evidenceId}`"
              :checked="!!report.reviewedAt"
              :disabled="!pending || !report.openedAt || !!report.reviewedAt || detail.saving"
              @click.prevent="detail.mark(report.evidenceId, 'REVIEW')"
            />
          </td>
        </tr>
      </DataTable>
    </div>

    <template v-if="detail.saveFailure">
      <FailureMessage :failure="detail.saveFailure" />
      <button type="button" @click="detail.load(String(review.reviewId))">
        {{ t('requirements.reload') }}
      </button>
    </template>

    <div v-if="open" class="buttons">
      <button type="button" :disabled="detail.saving" @click="leave">
        {{ t('evidence.back') }}
      </button>
      <button
        v-if="pending && !open.reviewedAt"
        type="button"
        class="primary"
        :disabled="!open.openedAt || detail.saving"
        @click="detail.mark(open.evidenceId, 'REVIEW')"
      >
        {{ t('evidence.mark') }}
      </button>
    </div>
    <div v-else class="buttons">
      <button type="button" :disabled="detail.saving" @click="emit('close')">
        {{ t('dialog.close') }}
      </button>
      <template v-if="pending">
        <button type="button" :disabled="detail.saving" @click="decide('return')">
          {{ t('evidence.return') }}
        </button>
        <div class="accept">
          <button
            type="button"
            class="primary"
            :disabled="!!blocked || detail.saving"
            :aria-describedby="blocked ? hint : undefined"
            @click="decide('accept')"
          >
            {{ t('evidence.accept') }}
          </button>
          <small v-if="blocked" :id="hint">{{ blocked }}</small>
        </div>
      </template>
    </div>
  </ModalDialog>

  <ReturnForm
    v-if="deciding === 'return'"
    :version="response.version"
    :saving="detail.saving"
    @close="deciding = null"
    @submit="(reason) => finish(detail.returnToIt(reason))"
  />
  <ModalDialog
    v-if="deciding === 'accept'"
    :title="t('evidence.accept')"
    :locked="detail.saving"
    @close="deciding = null"
  >
    <p>{{ t('evidence.acceptText', { device: review.assignment.deviceRef }) }}</p>
    <ul>
      <li v-for="report in reports" :key="report.evidenceId">
        {{ t(`control.${report.controlCode}`) }}:
        <b>{{ show(report.controlCode, report.observedValue) }}</b>
      </li>
    </ul>
    <p class="warning">{{ t('evidence.acceptWarning') }}</p>
    <div class="buttons">
      <button type="button" :disabled="detail.saving" @click="deciding = null">
        {{ t('requirements.cancel') }}
      </button>
      <button
        type="button"
        class="primary"
        :disabled="detail.saving"
        @click="finish(detail.accept())"
      >
        {{ t(detail.saving ? 'evidence.accepting' : 'evidence.accept') }}
      </button>
    </div>
  </ModalDialog>
</template>

<style scoped>
.progress {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 6px 12px;
  margin: 12px 0;
}

.progress [role='status'] {
  margin-left: auto;
}

.view {
  padding: 6px 11px;
  white-space: nowrap;
}

.value {
  min-width: 130px;
}

input[type='checkbox'] {
  width: 20px;
  height: 20px;
}

.accept {
  max-width: 340px;
}

.accept button {
  width: 100%;
}

.accept small {
  margin-top: 4px;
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

/* On a phone, each report becomes a block, so its button and box stay on the screen. */
@media (max-width: 760px) {
  :deep(thead) {
    display: none;
  }

  tr {
    display: grid;
    grid-template-columns: 1fr auto;
    align-items: center;
    padding: 8px 0;
    border-top: 1px solid #e3ecec;
  }

  tr > * {
    padding: 4px 9px;
    border-top: none;
  }

  .mark {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  .mark::before {
    content: attr(data-label);
  }

  .accept {
    flex: 1 0 100%;
    max-width: none;
  }
}
</style>
