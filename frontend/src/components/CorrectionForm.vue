<script setup lang="ts">
import { computed, nextTick, ref, useId, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

import type { CorrectionInput } from '@/types/reviewDetail'
import { todayInJapan } from '@/utils/dateTime'

/** Due date and instructions of a correction request. Emits them once they are complete. */
const props = defineProps<{ disabled: boolean; rejected: string[] }>()
const emit = defineEmits<{ submit: [input: CorrectionInput] }>()

const MAX_LENGTH = 1000

const { t } = useI18n()
const id = useId()

const dueDate = ref('')
const instructions = ref('')
/** Messages appear after the first attempt. */
const checked = ref(false)
const form = useTemplateRef('form')

/** Counts an emoji as one character, like the backend. */
const length = computed(() => [...instructions.value.trim()].length)
const dateProblem = computed(() => {
  if (!dueDate.value) return 'gaps.dueDateMissing'
  return dueDate.value < todayInJapan() ? 'gaps.dueDatePast' : null
})
const textProblem = computed(() => {
  if (!length.value) return 'gaps.instructionsMissing'
  return length.value > MAX_LENGTH ? 'gaps.instructionsLength' : null
})
const isInvalid = (field: string, problem: string | null) =>
  (checked.value && !!problem) || props.rejected.includes(field) || undefined

async function submit() {
  if (props.disabled) return
  checked.value = true
  if (!dateProblem.value && !textProblem.value) {
    emit('submit', { dueDate: dueDate.value, instructions: instructions.value.trim() })
    return
  }
  await nextTick()
  form.value?.querySelector<HTMLElement>('[aria-invalid=true]')?.focus()
}
</script>

<template>
  <form ref="form" class="panel" novalidate @submit.prevent="submit">
    <h2>{{ t('gaps.form') }}</h2>
    <fieldset :disabled="disabled">
      <legend class="sr-only">{{ t('gaps.form') }}</legend>
      <div class="fields">
        <div class="owner">
          <span>{{ t('gaps.owner') }}</span>
          <b>{{ t('gaps.ownerIT') }}</b>
        </div>
        <label>
          {{ t('gaps.dueDateInput') }}
          <input
            v-model="dueDate"
            type="date"
            :min="todayInJapan()"
            max="9999-12-31"
            :aria-invalid="isInvalid('dueDate', dateProblem)"
            :aria-describedby="`${id}-date`"
          />
          <small :id="`${id}-date`" class="error">
            {{ checked && dateProblem ? t(dateProblem) : '' }}
          </small>
        </label>
      </div>
      <label>
        {{ t('gaps.instructions') }}
        <textarea
          v-model="instructions"
          rows="4"
          :placeholder="t('gaps.instructionsExample')"
          :aria-invalid="isInvalid('instructions', textProblem)"
          :aria-describedby="`${id}-text ${id}-count`"
        ></textarea>
      </label>
      <div class="below">
        <small :id="`${id}-text`" class="error">
          {{ checked && textProblem ? t(textProblem, { max: MAX_LENGTH }) : '' }}
        </small>
        <small :id="`${id}-count`" :class="{ error: length > MAX_LENGTH }">
          {{ t('gaps.characters', { count: length, max: MAX_LENGTH }) }}
        </small>
      </div>
      <div class="buttons">
        <button type="submit" class="primary">{{ t('gaps.create') }}</button>
      </div>
    </fieldset>
  </form>
</template>

<style scoped>
form {
  margin-top: 18px;
}

fieldset {
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}

.fields {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 20px;
  margin-top: 8px;
}

.owner {
  margin: 8px 0 6px;
}

.owner span {
  display: block;
  margin-bottom: 16px;
  font-weight: 600;
}

input,
textarea {
  display: block;
  margin-top: 6px;
  font-weight: 400;
}

textarea {
  resize: vertical;
}

.below {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}

.error {
  color: var(--bad-text);
  font-weight: 400;
}

@media (max-width: 760px) {
  .fields {
    grid-template-columns: 1fr;
  }

  .owner span {
    margin-bottom: 4px;
  }
}
</style>
