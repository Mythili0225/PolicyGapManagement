<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import type { ReviewStatus } from '@/types/review'
import { WORKFLOW } from '@/utils/workflow'

defineProps<{ status: ReviewStatus }>()

const { t } = useI18n()
</script>

<template>
  <span class="pill" :class="WORKFLOW[status].tone">{{ t(`status.${status}`) }}</span>
</template>
