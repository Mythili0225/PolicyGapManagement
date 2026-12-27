<script setup lang="ts">
import { onMounted } from 'vue'
import { useI18n } from 'vue-i18n'

import BackendStatus from '@/components/BackendStatus.vue'
import { useBackendStore } from '@/stores/backend'

const { t } = useI18n()
const backend = useBackendStore()

onMounted(() => backend.check())
</script>

<template>
  <div class="panel">
    <div class="intro">
      <div class="kicker">PolicyGapManagement &nbsp;/&nbsp; GRC</div>
      <h1 lang="ja">{{ t('app.title', {}, { locale: 'ja' }) }}</h1>
      <p lang="en">{{ t('app.title', {}, { locale: 'en' }) }}</p>
    </div>
    <div class="check">
      <h2>{{ t('setup.heading') }}</h2>
      <p>{{ t('setup.description') }}</p>
      <BackendStatus />
    </div>
  </div>
</template>

<style scoped>
.panel {
  display: grid;
  grid-template-columns: 0.94fr 1.18fr;
  max-width: 880px;
  margin: 10vh auto 0;
  overflow: hidden;
  border: 1px solid var(--line);
  border-radius: 22px;
  background: var(--surface);
  box-shadow: 0 20px 54px #193c4712;
}

.intro {
  padding: 42px;
  background: linear-gradient(135deg, #103946, #006f66);
  color: white;
}

.intro h1 {
  word-break: auto-phrase;
}

.intro p {
  margin-top: 12px;
  color: #d0ebe9;
}

.kicker {
  margin-bottom: 15px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 1.4px;
}

.check {
  align-self: center;
  padding: 44px;
}

@media (max-width: 760px) {
  .panel {
    display: block;
    margin: 15px auto;
  }

  .intro,
  .check {
    padding: 25px;
  }
}
</style>
