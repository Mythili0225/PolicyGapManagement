<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import type { ReviewStatus } from '@/types/review'
import { STEPS, WORKFLOW } from '@/utils/workflow'

const props = defineProps<{ status: ReviewStatus }>()

const { t } = useI18n()
const current = computed(() => STEPS.indexOf(WORKFLOW[props.status].step))
</script>

<template>
  <ol :aria-label="t('steps.label')">
    <li
      v-for="(step, index) in STEPS"
      :key="step"
      :class="{ done: index < current, now: index === current }"
      :aria-current="index === current ? 'step' : undefined"
    >
      <span aria-hidden="true">{{ index < current ? '✓' : index + 1 }}</span>
      {{ t(`steps.${step}`) }}
      <span v-if="index < current" class="sr-only">{{ t('steps.done') }}</span>
    </li>
  </ol>
</template>

<style scoped>
ol {
  display: flex;
  gap: 4px;
  overflow: auto;
  margin: 20px 0 0;
  padding: 0 0 8px;
  list-style: none;
}

li {
  position: relative;
  flex: 1;
  padding: 10px 7px 0;
  border-top: 4px solid #cbdadc;
  color: #516774;
  font-size: 13px;
  white-space: nowrap;
}

.done {
  border-color: #119882;
  color: #006257;
}

.now {
  border-color: var(--green);
  color: #00584c;
  font-weight: bold;
}

@media (max-width: 760px) {
  li {
    font-size: 12px;
  }
}
</style>
