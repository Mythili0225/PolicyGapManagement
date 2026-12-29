<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import type { ApiFailure } from '@/types/session'

defineProps<{ failure: ApiFailure }>()

const { t } = useI18n()
</script>

<template>
  <div class="failure" role="alert">
    {{ t(`failure.${failure.key}`) }}
    <small v-if="failure.traceId">{{ t('failure.traceId') }}: {{ failure.traceId }}</small>
  </div>
</template>

<style scoped>
.failure {
  margin: 18px 0;
  padding: 12px 15px;
  border-left: 4px solid var(--bad-text);
  border-radius: 5px;
  background: var(--bad-bg);
  color: var(--bad-text);
}

small {
  margin-top: 4px;
  color: inherit;
  overflow-wrap: anywhere;
}
</style>
