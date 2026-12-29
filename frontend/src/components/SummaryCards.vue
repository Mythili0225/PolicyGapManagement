<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import AppIcon, { type IconName } from '@/components/AppIcon.vue'
import type { ReviewCounts } from '@/types/review'

defineProps<{ counts: ReviewCounts }>()

const { t } = useI18n()

const CARDS: { count: keyof ReviewCounts; icon: IconName; color: string }[] = [
  { count: 'totalDevices', icon: 'devices', color: '#3378ba' },
  { count: 'pendingReviews', icon: 'history', color: '#bd7615' },
  { count: 'approvedDevices', icon: 'approval', color: '#008570' },
  { count: 'openGaps', icon: 'gaps', color: '#c34858' },
]
</script>

<template>
  <dl>
    <div v-for="card in CARDS" :key="card.count">
      <dt>{{ t(`dashboard.${card.count}`) }}</dt>
      <dd>{{ counts[card.count] }}</dd>
      <AppIcon :name="card.icon" :style="{ color: card.color }" />
    </div>
  </dl>
</template>

<style scoped>
dl {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 15px;
  margin: 18px 0 0;
}

div {
  position: relative;
  padding: 21px 23px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
}

dt {
  color: var(--muted);
  font-size: 12px;
}

dd {
  margin: 9px 0 0;
  font-size: 30px;
  font-weight: bold;
  line-height: 1.25;
}

svg {
  position: absolute;
  top: 24px;
  right: 18px;
  width: 40px;
}

@media (max-width: 1080px) {
  dl {
    gap: 9px;
  }

  svg {
    display: none;
  }
}

@media (max-width: 760px) {
  dl {
    grid-template-columns: 1fr 1fr;
  }

  div {
    padding: 15px;
  }

  dd {
    font-size: 23px;
  }
}
</style>
