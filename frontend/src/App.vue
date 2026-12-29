<script setup lang="ts">
import { watchEffect } from 'vue'
import { useI18n } from 'vue-i18n'
import { RouterView, useRoute } from 'vue-router'

import DefaultLayout from '@/layouts/DefaultLayout.vue'

const { t, locale } = useI18n()
const route = useRoute()

// Screen readers and font selection depend on the document language.
watchEffect(() => {
  document.documentElement.lang = locale.value
})
</script>

<template>
  <DefaultLayout>
    <!-- No route is active until the first session check has finished. -->
    <p v-if="!route.matched.length" class="loading" role="status">
      <span class="spinner" aria-hidden="true"></span>
      {{ t('loading') }}
    </p>
    <RouterView />
  </DefaultLayout>
</template>

<style scoped>
.loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 20vh;
}
</style>
