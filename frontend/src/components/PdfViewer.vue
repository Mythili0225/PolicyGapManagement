<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { useI18n } from 'vue-i18n'

import FailureMessage from '@/components/FailureMessage.vue'
import type { ApiFailure } from '@/types/session'
import { toApiFailure } from '@/utils/apiFailure'

/** Shows one PDF, which it loads itself. Give it a key to show another one. */
const props = defineProps<{
  fetchFile: () => Promise<Blob>
  title: string
  fileName: string
  /** Shown if the server has no such file. */
  missing: string
}>()
/** The officer can see the document now, here or in the tab or file they asked for. */
const emit = defineEmits<{ shown: [] }>()

const { t } = useI18n()

const url = ref('')
const failure = ref<ApiFailure | null>(null)
// Mobile browsers usually cannot show a PDF inside a page.
const canPreview = navigator.pdfViewerEnabled !== false
let active = true

async function load() {
  failure.value = null
  try {
    const document = await props.fetchFile()
    if (active) url.value = URL.createObjectURL(document)
  } catch (error) {
    if (active) failure.value = toApiFailure(error)
  }
}

void load()

onBeforeUnmount(() => {
  active = false
  if (url.value) URL.revokeObjectURL(url.value)
})
</script>

<template>
  <template v-if="failure">
    <p v-if="failure.key === 'M03'" class="missing" role="alert">{{ missing }}</p>
    <template v-else>
      <FailureMessage :failure="failure" />
      <button type="button" @click="load">{{ t('dashboard.retry') }}</button>
    </template>
  </template>
  <p v-else-if="!url" class="waiting" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>
  <template v-else>
    <iframe v-if="canPreview" :src="url" :title="title" @load="emit('shown')"></iframe>
    <p v-else class="missing">{{ t('agreement.noPreview') }}</p>
    <div class="links">
      <a :href="url" target="_blank" rel="noopener" @click="emit('shown')">
        {{ t('agreement.newTab') }}
      </a>
      <a :href="url" :download="fileName" @click="emit('shown')">{{ t('agreement.download') }}</a>
    </div>
  </template>
</template>

<style scoped>
iframe {
  display: block;
  width: 100%;
  height: calc(100dvh - 275px);
  min-height: 240px;
  border: 1px solid var(--line);
  border-radius: 8px;
}

.waiting {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  min-height: 240px;
}

.missing {
  padding: 30px 10px;
  text-align: center;
}

.links {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 20px;
  margin: 12px 0;
}

a {
  color: var(--green);
  font-weight: 600;
}
</style>
