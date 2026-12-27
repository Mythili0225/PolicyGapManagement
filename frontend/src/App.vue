<script setup lang="ts">
import { watchEffect } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterView } from 'vue-router'

import DefaultLayout from '@/layouts/DefaultLayout.vue'

const { locale } = useI18n()

// Screen readers and font selection depend on the document language.
watchEffect(() => {
  document.documentElement.lang = locale.value
})
</script>

<template>
  <DefaultLayout>
    <RouterView />
  </DefaultLayout>
</template>
