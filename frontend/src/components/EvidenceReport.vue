<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import DetailList from '@/components/DetailList.vue'
import PdfViewer from '@/components/PdfViewer.vue'
import { fetchEvidence } from '@/services/reviews'
import type { ReviewDetail } from '@/types/reviewDetail'
import { useControlValue } from '@/utils/controlValue'
import { formatJst } from '@/utils/dateTime'
import { type Report, reviewState } from '@/utils/evidence'
import { localize } from '@/utils/localize'

/** One report: what it should prove, and the stored PDF. */
const props = defineProps<{ report: Report; review: ReviewDetail }>()
defineEmits<{ shown: [] }>()

const { t, locale } = useI18n()
const { show, required } = useControlValue()

const name = computed(() => `EV-${props.report.evidenceId}`)
const state = computed(() => reviewState(props.report))

const subject = computed(() => {
  const { clientRef, projectName, employeeName } = props.review.assignment
  const { rule } = props.report
  return [
    { label: t('gaps.evidenceId'), value: name.value },
    { label: t('evidence.version'), value: String(props.review.request!.history[0]!.version) },
    { label: t('assignment.client'), value: clientRef },
    { label: t('assignment.project'), value: localize(projectName, locale.value) },
    { label: t('dashboard.employee'), value: localize(employeeName, locale.value) },
    { label: t('assignment.deviceId'), value: props.report.deviceRef },
    { label: t('requirements.control'), value: t(`control.${rule.controlCode}`) },
    { label: t('evidence.clause'), value: `${props.review.policy.version} ${rule.clause}` },
  ]
})
const test = computed(() => {
  const { rule, before, controlCode, observedValue } = props.report
  return [
    { label: t('requirements.target'), value: required(rule) },
    { label: t('evidence.before'), value: show(controlCode, before) },
    { label: t('gaps.observed'), value: show(controlCode, observedValue) },
    { label: t('gaps.tester'), value: props.report.tester },
    { label: t('gaps.testedAt'), value: formatJst(new Date(props.report.testedAt)) },
    { label: t('evidence.procedure'), value: props.report.procedure },
    { label: t('evidence.result'), value: props.report.result },
  ]
})
</script>

<template>
  <div class="states">
    <span class="pill" :class="state.tone">{{ t(state.key) }}</span>
    <span class="pill warn">{{ t('gaps.simulated') }}</span>
  </div>
  <p v-if="report.wrongDevice" class="problem" role="note">
    {{
      t('evidence.wrongDevice', {
        report: name,
        device: report.deviceRef,
        assigned: review.assignment.deviceRef,
      })
    }}
  </p>
  <div class="details">
    <DetailList :title="t('evidence.subject')" :rows="subject" />
    <DetailList :title="t('evidence.test')" :rows="test" />
  </div>
  <p>{{ t('evidence.bilingual') }}</p>
  <PdfViewer
    :fetch-file="() => fetchEvidence(report.evidenceId)"
    :title="name"
    :file-name="`${name}.pdf`"
    :missing="t('evidence.missing')"
    @shown="$emit('shown')"
  />
</template>

<style scoped>
.states {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin: 10px 0;
}

.details {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px 30px;
  margin: 14px 0;
}

.problem {
  padding: 11px 14px;
  border-radius: 5px;
  background: var(--bad-bg);
  color: var(--bad-text);
}

@media (max-width: 760px) {
  .details {
    grid-template-columns: 1fr;
  }
}
</style>
