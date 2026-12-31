<script setup lang="ts">
import { useId } from 'vue'
import { useI18n } from 'vue-i18n'

import type { ControlCode, Outcome, Rule } from '@/types/reviewDetail'
import { type Draft, TARGETS } from '@/utils/controls'

/** What the table shows for one control. Without an outcome, the value has not been compared yet. */
export interface Row {
  value: string | null
  /** The first recorded value, if a correction has replaced it. */
  initial: string | null
  outcome: Outcome | null
}

/** Confirmed requirements next to the settings of the device. Only the settings can be edited. */
defineProps<{
  rules: Rule[]
  rows: Record<ControlCode, Row>
  editable: boolean
  invalid: ControlCode[]
}>()
const draft = defineModel<Draft>({ required: true })

const { t } = useI18n()
const id = useId()

const TONES: Record<Outcome, string> = { PASS: 'ok', GAP: 'bad', UNVERIFIED: 'warn' }

function show(code: ControlCode, value: string) {
  return TARGETS[code] ? t(`target.${value}`) : t('requirements.minutes', { minutes: value })
}
</script>

<template>
  <div class="scroll">
    <table aria-labelledby="settings-heading">
      <thead>
        <tr>
          <th scope="col">{{ t('requirements.control') }}</th>
          <th scope="col">{{ t('requirements.target') }}</th>
          <th scope="col">{{ t('device.value') }}</th>
          <th scope="col">{{ t('device.result') }}</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="{ controlCode: code, clause, operator, targetValue } in rules" :key="code">
          <th scope="row">
            <span :id="`${id}-${code}`">{{ t(`control.${code}`) }}</span>
            <small>{{ clause }}</small>
          </th>
          <td>
            <template v-if="operator === 'LTE'">
              <span aria-hidden="true">≤</span>
              <span class="sr-only">{{ t('operator.LTE') }}</span>
            </template>
            {{ show(code, targetValue) }}
          </td>
          <td>
            <template v-if="!editable">
              {{ rows[code].value === null ? '—' : show(code, rows[code].value) }}
              <small v-if="rows[code].initial">
                {{ t('device.initially', { value: show(code, rows[code].initial) }) }}
              </small>
            </template>
            <select
              v-else-if="TARGETS[code]"
              v-model="draft[code]"
              :aria-labelledby="`${id}-${code}`"
              :aria-invalid="invalid.includes(code) || undefined"
            >
              <option value="">{{ t('device.notEntered') }}</option>
              <option v-for="value in TARGETS[code]" :key="value" :value="value">
                {{ t(`target.${value}`) }}
              </option>
            </select>
            <span v-else class="minutes">
              <input
                v-model="draft[code]"
                type="number"
                inputmode="numeric"
                min="1"
                step="1"
                :aria-labelledby="`${id}-${code}`"
                :aria-describedby="`${id}-unit`"
                :aria-invalid="invalid.includes(code) || undefined"
              />
              <span :id="`${id}-unit`">{{ t('requirements.unit') }}</span>
            </span>
            <small v-if="editable && invalid.includes(code)" class="error">
              {{ t(TARGETS[code] ? 'device.selectValue' : 'device.enterMinutes') }}
            </small>
          </td>
          <td>
            <span v-if="rows[code].outcome" class="pill" :class="TONES[rows[code].outcome]">
              {{ t(`outcome.${rows[code].outcome}`) }}
            </span>
            <template v-else>{{ t('dashboard.notAssessed') }}</template>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.scroll {
  position: relative;
  overflow: auto;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  text-align: left;
}

th,
td {
  padding: 13px 19px;
  border-top: 1px solid #e3ecec;
}

thead th {
  background: #f7f9fa;
  color: #496372;
  font-size: 12px;
  white-space: nowrap;
}

tbody small {
  font-weight: 400;
}

select,
input {
  padding: 7px 12px;
}

select {
  min-width: 120px;
}

select[aria-invalid='true'] {
  border-color: var(--bad-text);
}

/* Keeps short Japanese words on one line. */
td:last-child {
  word-break: keep-all;
}

.minutes {
  display: flex;
  align-items: center;
  gap: 8px;
}

.minutes input {
  width: 90px;
}

.pill {
  white-space: nowrap;
}

tbody .error {
  margin-top: 4px;
  color: var(--bad-text);
}

@media (max-width: 760px) {
  th,
  td {
    padding: 11px 7px;
  }

  th:first-child {
    padding-left: 12px;
  }

  select,
  .minutes input {
    width: 88px;
    min-width: 0;
    padding: 7px 6px;
  }

  .minutes {
    gap: 4px;
  }

  .minutes input {
    width: 64px;
  }
}
</style>
