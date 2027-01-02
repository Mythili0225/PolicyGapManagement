<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import DataTable from '@/components/DataTable.vue'
import type { ControlCode, ReviewDetail, Run } from '@/types/reviewDetail'
import { useControlValue } from '@/utils/controlValue'
import { formatJst } from '@/utils/dateTime'

/** What the officer decides on in S08: both assessments, the accepted evidence and the approval checks. */
const props = defineProps<{ review: ReviewDetail }>()

const { t } = useI18n()
const { show, required } = useControlValue()

const finding = (run: Run | null, code: ControlCode) =>
  run?.findings.find((entry) => entry.controlCode === code)

const results = computed(() =>
  props.review.policy.rules.map((rule) => ({
    rule,
    initial: finding(props.review.initialRun, rule.controlCode),
    latest: finding(props.review.latestRun, rule.controlCode),
    // A control that was corrected twice is proven by the later report.
    evidence: props.review.acceptedEvidence
      .filter(({ report }) => report.controlCode === rule.controlCode)
      .at(-1),
  })),
)
</script>

<template>
  <section v-if="review.latestRun && review.initialRun" class="panel table">
    <div class="heading">
      <h2>{{ t('approval.results') }}</h2>
      <span class="totals">
        {{ t('approval.initial') }}:
        <b>{{ review.initialRun.passedCount }}/{{ review.initialRun.requiredCount }}</b>
        <span aria-hidden="true"> → </span>
        {{ t('approval.final') }}:
        <b>{{ review.latestRun.passedCount }}/{{ review.latestRun.requiredCount }}</b>
      </span>
    </div>
    <DataTable
      :label="t('approval.results')"
      :columns="[
        t('requirements.control'),
        t('requirements.target'),
        t('approval.initial'),
        t('approval.final'),
        t('gaps.evidenceId'),
      ]"
    >
      <tr v-for="{ rule, initial, latest, evidence } in results" :key="rule.controlCode">
        <th scope="row">
          {{ t(`control.${rule.controlCode}`) }}
          <small>{{ rule.clause }}</small>
        </th>
        <td class="value">{{ required(rule) }}</td>
        <td v-for="(entry, index) in [initial, latest]" :key="index" class="value">
          <template v-if="entry">
            {{ show(rule.controlCode, entry.effectiveValue) }}
            <span class="pill" :class="entry.outcome === 'PASS' ? 'ok' : 'bad'">
              {{ t(`outcome.${entry.outcome}`) }}
            </span>
          </template>
        </td>
        <td class="value">
          {{ evidence ? `EV-${evidence.report.evidenceId}` : t('approval.notRequired') }}
        </td>
      </tr>
    </DataTable>
  </section>

  <section v-if="review.latestRun" class="panel table">
    <div class="heading">
      <h2>{{ t('approval.corrected') }}</h2>
      <span v-if="review.acceptedEvidence.length" class="pill warn">
        {{ t('gaps.simulated') }}
      </span>
    </div>
    <p v-if="!review.acceptedEvidence.length" class="empty">
      {{ t(review.request ? 'approval.noneAccepted' : 'approval.noCorrections') }}
    </p>
    <DataTable
      v-else
      :label="t('approval.corrected')"
      :columns="[
        t('gaps.evidenceId'),
        t('gaps.number'),
        t('evidence.version'),
        t('requirements.control'),
        t('evidence.change'),
        t('assignment.deviceId'),
        t('gaps.decision'),
        t('approval.reviewedAt'),
      ]"
    >
      <tr
        v-for="{ report, correctionId, version, previousValue } in review.acceptedEvidence"
        :key="report.evidenceId"
      >
        <th scope="row">EV-{{ report.evidenceId }}</th>
        <td>CA-{{ correctionId }}</td>
        <td>{{ version }}</td>
        <td>{{ t(`control.${report.controlCode}`) }}</td>
        <td class="value">
          {{ show(report.controlCode, previousValue) }} <span aria-hidden="true">→</span>
          {{ show(report.controlCode, report.observedValue) }}
        </td>
        <td class="value">{{ report.deviceRef }}</td>
        <td>
          <span class="pill ok">{{ t('gaps.ACCEPTED') }}</span>
        </td>
        <td class="value">
          {{ report.reviewedAt ? formatJst(new Date(report.reviewedAt)) : '—' }}
        </td>
      </tr>
    </DataTable>
  </section>

  <section class="panel checks">
    <h2>{{ t('approval.checks') }}</h2>
    <ul>
      <li v-for="{ code, passed } in review.approvalChecks" :key="code">
        <span class="pill" :class="passed ? 'ok' : 'warn'">
          {{ t(passed ? 'approval.met' : 'approval.unmet') }}
        </span>
        {{ t(`approval.${code}`) }}
      </li>
    </ul>
  </section>
</template>

<style scoped>
.panel {
  margin-top: 18px;
}

.table {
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

.totals {
  margin-left: auto;
}

.empty {
  margin: 0;
  padding: 0 19px 18px;
}

.value .pill {
  margin-left: 4px;
}

ul {
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

li {
  display: grid;
  grid-template-columns: 76px 1fr;
  align-items: center;
  gap: 12px;
  padding: 8px 0;
  border-top: 1px solid #e3ecec;
}

li .pill {
  text-align: center;
}

@media (max-width: 760px) {
  .totals {
    margin-left: 0;
  }
}
</style>
