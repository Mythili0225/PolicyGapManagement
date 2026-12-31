<script setup lang="ts">
import { computed, nextTick, ref, useId, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

import ModalDialog from '@/components/ModalDialog.vue'

/** Asks why the evidence goes back to IT. Emits the reason once it is complete. */
const props = defineProps<{ version: number; saving: boolean }>()
const emit = defineEmits<{ close: []; submit: [reason: string] }>()

const MAX_LENGTH = 500

const { t } = useI18n()
const id = useId()

const reason = ref('')
/** Messages appear after the first attempt. */
const checked = ref(false)
const field = useTemplateRef('field')

/** Counts an emoji as one character, like the backend. */
const length = computed(() => [...reason.value.trim()].length)
const problem = computed(() => {
  if (!length.value) return 'evidence.reasonMissing'
  return length.value > MAX_LENGTH ? 'gaps.instructionsLength' : null
})

async function submit() {
  if (props.saving) return
  checked.value = true
  if (!problem.value) {
    emit('submit', reason.value.trim())
    return
  }
  await nextTick()
  field.value?.focus()
}
</script>

<template>
  <ModalDialog :title="t('evidence.returnTitle')" :locked="saving" @close="emit('close')">
    <form novalidate @submit.prevent="submit">
      <p>{{ t('evidence.returnText', { version }) }}</p>
      <label>
        {{ t('evidence.reason') }}
        <textarea
          ref="field"
          v-model="reason"
          rows="4"
          :disabled="saving"
          :placeholder="t('evidence.reasonExample')"
          :aria-invalid="(checked && !!problem) || undefined"
          :aria-describedby="`${id}-text ${id}-count`"
        ></textarea>
      </label>
      <div class="below">
        <small :id="`${id}-text`" class="error">
          {{ checked && problem ? t(problem, { max: MAX_LENGTH }) : '' }}
        </small>
        <small :id="`${id}-count`" :class="{ error: length > MAX_LENGTH }">
          {{ t('gaps.characters', { count: length, max: MAX_LENGTH }) }}
        </small>
      </div>
      <div class="buttons">
        <button type="button" :disabled="saving" @click="emit('close')">
          {{ t('requirements.cancel') }}
        </button>
        <button type="submit" class="primary" :disabled="saving">
          {{ t(saving ? 'evidence.returning' : 'evidence.return') }}
        </button>
      </div>
    </form>
  </ModalDialog>
</template>

<style scoped>
textarea {
  display: block;
  margin-top: 6px;
  font-weight: 400;
  resize: vertical;
}

.below {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}

.error {
  color: var(--bad-text);
}
</style>
