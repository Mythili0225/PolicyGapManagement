<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import { storeLocale } from '@/locales'

const { t, locale } = useI18n()
const other = computed(() => (locale.value === 'ja' ? 'en' : 'ja'))

function change() {
  const chosen = other.value
  locale.value = chosen
  storeLocale(chosen)
}
</script>

<template>
  <button type="button" class="link" :lang="other" @click="change">
    {{ t('language.switch') }}
  </button>
</template>
