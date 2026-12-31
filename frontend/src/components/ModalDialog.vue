<script setup lang="ts">
import { onBeforeUnmount, onMounted, useId, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

/** Open for as long as it is rendered. The browser keeps the focus inside and returns it afterwards. */
const props = defineProps<{ title: string; wide?: boolean; locked?: boolean }>()
const emit = defineEmits<{ close: [] }>()

const { t } = useI18n()
const heading = useId()
const dialog = useTemplateRef('dialog')

onMounted(() => dialog.value?.showModal())
onBeforeUnmount(() => dialog.value?.close())

function close() {
  if (!props.locked) emit('close')
}
</script>

<template>
  <dialog ref="dialog" :class="{ wide }" :aria-labelledby="heading" @cancel.prevent="close">
    <div class="heading">
      <h2 :id="heading">{{ title }}</h2>
      <button
        type="button"
        class="link"
        :aria-label="t('dialog.close')"
        :disabled="locked"
        @click="close"
      >
        <span aria-hidden="true">✕</span>
      </button>
    </div>
    <slot />
  </dialog>
</template>

<style scoped>
dialog {
  width: min(560px, calc(100vw - 24px));
  max-height: calc(100dvh - 24px);
  padding: 20px 24px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
  color: inherit;
}

dialog.wide {
  width: min(1000px, calc(100vw - 24px));
}

dialog::backdrop {
  background: rgb(22 47 64 / 55%);
}

.heading {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

@media (max-width: 760px) {
  dialog {
    padding: 15px;
  }
}
</style>
