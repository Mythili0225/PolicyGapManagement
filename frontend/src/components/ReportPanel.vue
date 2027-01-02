<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

import FailureMessage from '@/components/FailureMessage.vue'
import { fetchReport } from '@/services/reviews'
import type { ApiFailure } from '@/types/session'
import { toApiFailure } from '@/utils/apiFailure'

/**
 * The report of an approved review. The backend writes it and records each one it generates, so nothing is
 * requested before the officer asks for it, and printing uses the page that is already on the screen.
 */
const props = defineProps<{ reviewId: number }>()

const { t, locale } = useI18n()

type Language = 'ja' | 'en'
const LANGUAGES = { ja: '日本語', en: 'English' }

const chosen = ref<Language | null>(null)
/** Follows the screen until the officer chooses another one. */
const language = computed<Language>(() => chosen.value ?? (locale.value === 'ja' ? 'ja' : 'en'))
const page = ref<{ url: string; language: Language } | null>(null)
const busy = ref<'csv' | 'print' | null>(null)
const failure = ref<ApiFailure | null>(null)
const frame = useTemplateRef('frame')
/** Print as soon as the browser has rendered the page. */
let printNext = false
let active = true

async function load(format: 'csv' | 'print') {
  if (busy.value) return null
  busy.value = format
  failure.value = null
  const lang = language.value
  try {
    const url = URL.createObjectURL(await fetchReport(props.reviewId, format, lang))
    if (active) return { url, language: lang }
    URL.revokeObjectURL(url)
  } catch (error) {
    if (active) failure.value = toApiFailure(error)
  } finally {
    busy.value = null
  }
  return null
}

function discard() {
  if (page.value) URL.revokeObjectURL(page.value.url)
  page.value = null
}

async function preview() {
  const loaded = await load('print')
  if (!loaded) {
    printNext = false
    return
  }
  discard()
  page.value = loaded
}

async function choose(next: Language) {
  if (next === language.value) return
  chosen.value = next
  failure.value = null
  const shown = !!page.value
  discard()
  if (shown) await preview()
}

function print() {
  if (page.value?.language === language.value) {
    frame.value?.contentWindow?.print()
    return
  }
  printNext = true
  void preview()
}

function rendered() {
  if (!printNext) return
  printNext = false
  frame.value?.contentWindow?.print()
}

async function download() {
  const file = await load('csv')
  if (!file) return
  const link = document.createElement('a')
  link.href = file.url
  link.download = `compliance-report-${props.reviewId}-${file.language}.csv`
  link.click()
  // The browser needs the address until it has started the download.
  setTimeout(() => URL.revokeObjectURL(file.url), 10_000)
}

onBeforeUnmount(() => {
  active = false
  discard()
})
</script>

<template>
  <section class="panel report" aria-labelledby="report-heading">
    <h2 id="report-heading">{{ t('report.title') }}</h2>
    <p>{{ t('report.guidance') }}</p>
    <div class="actions">
      <div class="languages" role="group" :aria-label="t('report.language')">
        <button
          v-for="(name, code) in LANGUAGES"
          :key="code"
          type="button"
          :lang="code"
          :aria-pressed="language === code"
          :disabled="!!busy"
          @click="choose(code)"
        >
          {{ name }}
        </button>
      </div>
      <button type="button" :disabled="!!busy" @click="download">
        {{ t(busy === 'csv' ? 'report.preparing' : 'report.csv') }}
      </button>
      <button v-if="!page" type="button" :disabled="!!busy" @click="preview">
        {{ t(busy === 'print' ? 'report.preparing' : 'report.preview') }}
      </button>
      <button type="button" class="primary" :disabled="!!busy" @click="print">
        {{ t('report.print') }}
      </button>
    </div>
    <FailureMessage v-if="failure" :failure="failure" />
    <template v-if="page">
      <!-- The page has no scripts. The sandbox still allows this screen to print it. -->
      <iframe
        ref="frame"
        :src="page.url"
        :title="t('report.preview')"
        sandbox="allow-same-origin allow-modals"
        @load="rendered"
      ></iframe>
      <a :href="page.url" target="_blank" rel="noopener">{{ t('agreement.newTab') }}</a>
    </template>
  </section>
</template>

<style scoped>
.report {
  margin-top: 18px;
}

.actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.languages {
  display: flex;
  margin-right: auto;
}

.languages button {
  border-radius: 0;
}

.languages button:first-child {
  border-radius: 8px 0 0 8px;
}

.languages button:last-child {
  margin-left: -1px;
  border-radius: 0 8px 8px 0;
}

.languages [aria-pressed='true'] {
  background: #dcf4ee;
  color: var(--green);
}

iframe {
  display: block;
  width: 100%;
  height: 70dvh;
  min-height: 360px;
  margin: 16px 0 10px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: white;
}

a {
  color: var(--green);
  font-weight: 600;
}

@media (max-width: 760px) {
  .actions > * {
    flex: 1 0 100%;
  }

  .languages button {
    flex: 1;
  }
}
</style>
