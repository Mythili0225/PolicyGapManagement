<script setup lang="ts">
import { computed, useId } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import type { Screen } from '@/utils/workflow'

const props = defineProps<{ screen: Screen; reviewId: number }>()

const { t } = useI18n()
const router = useRouter()
const hint = useId()

/** False until the screen is built. */
const available = computed(() => router.hasRoute(props.screen))

function open() {
  return router.push({ name: props.screen, params: { reviewId: props.reviewId } })
}
</script>

<template>
  <div class="screen">
    <button
      type="button"
      class="primary"
      :disabled="!available"
      :aria-describedby="available ? undefined : hint"
      @click="open"
    >
      <slot /> <span aria-hidden="true">→</span>
    </button>
    <small v-if="!available" :id="hint">{{ t('selected.unavailable') }}</small>
  </div>
</template>

<style scoped>
.screen {
  text-align: right;
}

small {
  margin-top: 4px;
}

@media (max-width: 760px) {
  .screen {
    flex: 1 0 100%;
    text-align: left;
  }

  button {
    width: 100%;
  }
}
</style>
