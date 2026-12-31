<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'

import FailureMessage from '@/components/FailureMessage.vue'
import ModalDialog from '@/components/ModalDialog.vue'
import { fetchAgreement } from '@/services/reviews'
import type { ApiFailure } from '@/types/session'
import { toApiFailure } from '@/utils/apiFailure'

/** Shows the agreement PDF of a review. It starts in the language of the screen. */
const props = defineProps<{ reviewId: number; version: string }>()
defineEmits<{ close: [] }>()

const { t, locale } = useI18n()

const LANGUAGES = { ja: '日本語', en: 'English' } as const
type Language = keyof typeof LANGUAGES

const language = ref<Language>(locale.value === 'ja' ? 'ja' : 'en')
const url = ref('')
const failure = ref<ApiFailure | null>(null)
// Mobile browsers usually cannot show a PDF inside a page.
const canPreview = navigator.pdfViewerEnabled !== false
let latest = 0

function release() {
  if (url.value) URL.revokeObjectURL(url.value)
  url.value = ''
}

async function load() {
  const request = ++latest
  release()
  failure.value = null
  try {
    const document = await fetchAgreement(props.reviewId, language.value)
    if (request === latest) url.value = URL.createObjectURL(document)
  } catch (error) {
    if (request === latest) failure.value = toApiFailure(error)
  }
}

watch(language, load, { immediate: true })

onBeforeUnmount(() => {
  latest++
  release()
})
</script>

<template>
  <ModalDialog :title="`${t('requirements.agreement')} ${version}`" wide @close="$emit('close')">
    <div class="tools" role="group" :aria-label="t('agreement.language')">
      <button
        v-for="(name, code) in LANGUAGES"
        :key="code"
        type="button"
        :lang="code"
        :aria-pressed="language === code"
        @click="language = code"
      >
        {{ name }}
      </button>
    </div>

    <template v-if="failure">
      <p v-if="failure.key === 'M03'" class="missing" role="alert">{{ t('agreement.missing') }}</p>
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
      <iframe
        v-if="canPreview"
        :key="url"
        :src="url"
        :title="`${t('requirements.agreement')} ${version}`"
      ></iframe>
      <p v-else class="missing">{{ t('agreement.noPreview') }}</p>
      <div class="links">
        <a :href="url" target="_blank" rel="noopener">{{ t('agreement.newTab') }}</a>
        <a :href="url" :download="`${version} ${language}.pdf`">{{ t('agreement.download') }}</a>
      </div>
    </template>

    <div class="footer">
      <button type="button" class="primary" @click="$emit('close')">{{ t('dialog.close') }}</button>
    </div>
  </ModalDialog>
</template>

<style scoped>
.tools,
.links,
.footer {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin: 12px 0;
}

.tools button {
  padding: 6px 13px;
}

.tools [aria-pressed='true'] {
  border-color: var(--green);
  background: #dcf4ee;
  color: var(--green);
}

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
  gap: 20px;
}

a {
  color: var(--green);
  font-weight: 600;
}

.footer {
  justify-content: flex-end;
  margin-bottom: 0;
}
</style>
