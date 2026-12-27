<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const { t, locale } = useI18n()
const other = computed(() => (locale.value === 'ja' ? 'en' : 'ja'))
</script>

<template>
  <button type="button" class="link" :lang="other" @click="locale = other">
    {{ t('language.switch') }}
  </button>
</template>
