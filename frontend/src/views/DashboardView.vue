<script setup lang="ts">
import { useI18n } from 'vue-i18n'

import FailureMessage from '@/components/FailureMessage.vue'
import { useSessionStore } from '@/stores/session'
import { localize } from '@/utils/localize'

// Placeholder for the dashboard (S02). It shows no review data.
const { t, locale } = useI18n()
const session = useSessionStore()
</script>

<template>
  <h1>{{ t('dashboard.title') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <section v-if="session.officer">
    <small>{{ t('dashboard.signedInAs') }}</small>
    <h2>{{ localize(session.officer.name, locale) }}</h2>
    <p>{{ t(`role.${session.officer.role}`) }}</p>
    <div class="notice">{{ t('dashboard.underDevelopment') }}</div>
  </section>
</template>

<style scoped>
section {
  margin-top: 18px;
  padding: 21px 23px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
}

.notice {
  margin: 18px 0 0;
  padding: 14px 17px;
  border-left: 4px solid var(--green);
  border-radius: 5px;
  background: #e1f2ee;
}
</style>
