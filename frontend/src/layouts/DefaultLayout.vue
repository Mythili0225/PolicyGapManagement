<script setup lang="ts">
import BrandLogo from '@/components/BrandLogo.vue'
import LanguageSwitch from '@/components/LanguageSwitch.vue'
</script>

<template>
  <header>
    <BrandLogo />
    <LanguageSwitch />
  </header>
  <main>
    <slot />
  </main>
</template>

<style scoped>
header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  min-height: 76px;
  padding: 14px 3%;
  border-bottom: 1px solid var(--line);
  background: var(--surface);
}

main {
  width: 100%;
  max-width: 1500px;
  margin: 0 auto;
  padding: 28px 3.6%;
}

@media (max-width: 760px) {
  main {
    padding: 18px 12px;
  }
}
</style>
