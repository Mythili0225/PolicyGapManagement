<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import AppIcon from '@/components/AppIcon.vue'
import { useReviewStore } from '@/stores/reviews'
import { SCREENS, type Screen } from '@/utils/workflow'

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const reviews = useReviewStore()

/** The other screens show the review in the address, or the one selected on the dashboard. Null if unavailable. */
function target(screen: Screen) {
  if (screen === 'home') return { name: screen }
  const reviewId = route.params.reviewId ?? reviews.selected?.reviewId
  return reviewId && router.hasRoute(screen) ? { name: screen, params: { reviewId } } : null
}
</script>

<template>
  <nav :aria-label="t('menu.label')">
    <small>{{ t('menu.label') }}</small>
    <template v-for="screen in SCREENS" :key="screen">
      <RouterLink v-if="target(screen)" :to="target(screen)!" class="entry">
        <AppIcon :name="screen" />
        {{ t(`menu.${screen}`) }}
      </RouterLink>
      <button v-else type="button" class="entry" disabled>
        <AppIcon :name="screen" />
        <span>
          {{ t(`menu.${screen}`) }}
          <small>{{ t('menu.unavailable') }}</small>
        </span>
      </button>
    </template>
  </nav>
</template>

<style scoped>
nav {
  padding: 25px 13px;
  border-right: 1px solid var(--line);
  background: var(--surface);
}

nav > small {
  margin: 12px;
  font-weight: bold;
}

.entry {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  margin: 3px 0;
  padding: 13px 12px;
  border: 0;
  border-radius: 8px;
  color: #425d6e;
  font-weight: 600;
  line-height: 1.4;
  text-align: left;
  text-decoration: none;
}

.entry:hover {
  background: #edf6f5;
}

.entry:disabled {
  background: none;
  opacity: 0.65;
}

.entry:focus-visible {
  outline: 3px solid var(--focus);
}

.entry.router-link-active {
  background: #dcf4ee;
  color: var(--green);
}

.entry small {
  font-size: 11px;
  font-weight: 400;
}

svg {
  flex: none;
  width: 19px;
  height: 19px;
}

@media (max-width: 1080px) {
  nav {
    display: flex;
    overflow: auto;
    padding: 7px 2%;
    border-right: 0;
    border-bottom: 1px solid var(--line);
  }

  nav > small {
    display: none;
  }

  .entry {
    flex: none;
    width: auto;
    max-width: none;
    padding: 10px;
    font-size: 13px;
    white-space: nowrap;
  }
}
</style>
