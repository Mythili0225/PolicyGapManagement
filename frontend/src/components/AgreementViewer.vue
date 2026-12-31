<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'

import ModalDialog from '@/components/ModalDialog.vue'
import PdfViewer from '@/components/PdfViewer.vue'
import { fetchAgreement } from '@/services/reviews'

/** Shows the agreement PDF of a review. It starts in the language of the screen. */
defineProps<{ reviewId: number; version: string }>()
defineEmits<{ close: [] }>()

const { t, locale } = useI18n()

const LANGUAGES = { ja: '日本語', en: 'English' } as const
type Language = keyof typeof LANGUAGES

const language = ref<Language>(locale.value === 'ja' ? 'ja' : 'en')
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

    <PdfViewer
      :key="language"
      :fetch-file="() => fetchAgreement(reviewId, language)"
      :title="`${t('requirements.agreement')} ${version}`"
      :file-name="`${version} ${language}.pdf`"
      :missing="t('agreement.missing')"
    />

    <div class="footer">
      <button type="button" class="primary" @click="$emit('close')">{{ t('dialog.close') }}</button>
    </div>
  </ModalDialog>
</template>

<style scoped>
.tools,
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

.footer {
  justify-content: flex-end;
  margin-bottom: 0;
}
</style>
