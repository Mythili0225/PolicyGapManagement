<script setup lang="ts">
import { useId } from 'vue'
import { useI18n } from 'vue-i18n'

import type { ControlCode, Rule } from '@/types/reviewDetail'
import { type Draft, MAX_LOCK_MINUTES, TARGETS } from '@/utils/controls'

/** The five rules. Without editable, the values are text. */
defineProps<{ rules: Rule[]; editable: boolean; invalid: ControlCode[] }>()
const draft = defineModel<Draft>({ required: true })

const { t } = useI18n()
const id = useId()
</script>

<template>
  <div class="scroll">
    <table aria-labelledby="requirements-heading">
      <thead>
        <tr>
          <th scope="col">{{ t('requirements.clause') }}</th>
          <th scope="col">{{ t('requirements.control') }}</th>
          <th scope="col">{{ t('requirements.operator') }}</th>
          <th scope="col">{{ t('requirements.target') }}</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="rule in rules" :key="rule.controlCode">
          <td>{{ rule.clause }}</td>
          <th :id="`${id}-${rule.controlCode}`" scope="row">
            {{ t(`control.${rule.controlCode}`) }}
          </th>
          <td>
            <span aria-hidden="true">{{ rule.operator === 'LTE' ? '≤' : '=' }}</span>
            {{ t(`operator.${rule.operator}`) }}
          </td>
          <td>
            <template v-if="!editable">
              {{
                TARGETS[rule.controlCode]
                  ? t(`target.${rule.targetValue}`)
                  : t('requirements.minutes', { minutes: rule.targetValue })
              }}
            </template>
            <select
              v-else-if="TARGETS[rule.controlCode]"
              v-model="draft[rule.controlCode]"
              :aria-labelledby="`${id}-${rule.controlCode}`"
              :aria-invalid="invalid.includes(rule.controlCode) || undefined"
            >
              <option v-for="value in TARGETS[rule.controlCode]" :key="value" :value="value">
                {{ t(`target.${value}`) }}
              </option>
            </select>
            <span v-else class="minutes">
              <input
                v-model="draft[rule.controlCode]"
                type="number"
                inputmode="numeric"
                min="1"
                :max="MAX_LOCK_MINUTES"
                step="1"
                :aria-labelledby="`${id}-${rule.controlCode}`"
                :aria-describedby="`${id}-unit`"
                :aria-invalid="invalid.includes(rule.controlCode) || undefined"
              />
              <span :id="`${id}-unit`">{{ t('requirements.unit') }}</span>
            </span>
            <small v-if="editable && invalid.includes(rule.controlCode)" class="error">
              {{
                TARGETS[rule.controlCode]
                  ? t('requirements.checkValue')
                  : t('requirements.lockRange', { max: MAX_LOCK_MINUTES })
              }}
            </small>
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
  white-space: nowrap;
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

.minutes {
  display: flex;
  align-items: center;
  gap: 8px;
}

.minutes input {
  width: 90px;
}

.error {
  margin-top: 4px;
  color: var(--bad-text);
}

@media (max-width: 760px) {
  th,
  td {
    padding: 11px 12px;
  }

  tbody th {
    min-width: 130px;
    white-space: normal;
  }
}
</style>
