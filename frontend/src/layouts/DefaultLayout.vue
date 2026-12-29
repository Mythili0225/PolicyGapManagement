<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

import BrandLogo from '@/components/BrandLogo.vue'
import LanguageSwitch from '@/components/LanguageSwitch.vue'
import NavigationMenu from '@/components/NavigationMenu.vue'
import OfficerMenu from '@/components/OfficerMenu.vue'
import { useSessionStore } from '@/stores/session'

const session = useSessionStore()
const route = useRoute()
const menu = computed(() => !!route.meta.menu && !!session.officer)
</script>

<template>
  <header>
    <BrandLogo />
    <LanguageSwitch class="push" />
    <OfficerMenu v-if="session.officer" :officer="session.officer" />
  </header>
  <div :class="{ shell: menu }">
    <NavigationMenu v-if="menu" />
    <main>
      <slot />
    </main>
  </div>
</template>

<style scoped>
header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  min-height: 76px;
  padding: 14px 3%;
  border-bottom: 1px solid var(--line);
  background: var(--surface);
}

.push {
  margin-left: auto;
}

.shell {
  display: grid;
  grid-template-columns: 225px minmax(0, 1fr);
  min-height: calc(100vh - 76px);
}

main {
  min-width: 0;
  width: 100%;
  max-width: 1500px;
  margin: 0 auto;
  padding: 28px 3.6%;
}

@media (max-width: 1080px) {
  .shell {
    display: block;
  }
}

@media (max-width: 760px) {
  header {
    gap: 6px;
  }

  header :deep(button) {
    padding: 9px;
    font-size: 12px;
  }

  main {
    padding: 18px 12px;
  }
}
</style>
