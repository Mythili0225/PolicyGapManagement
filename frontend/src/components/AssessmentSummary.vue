<script setup lang="ts">
import { useI18n } from 'vue-i18n'

/** Totals of the five checks. Null means that nothing has been compared yet. */
defineProps<{ total: number; passed: number | null; gaps: number | null; unverified: number }>()

const { t } = useI18n()
</script>

<template>
  <dl :aria-label="t('device.summary')">
    <div>
      <dt>{{ t('device.total') }}</dt>
      <dd>{{ total }}</dd>
    </div>
    <div>
      <dt>{{ t('dashboard.passed') }}</dt>
      <dd :class="{ ok: passed }">{{ passed ?? '—' }}</dd>
    </div>
    <div>
      <dt>{{ t('outcome.GAP') }}</dt>
      <dd :class="{ bad: gaps }">{{ gaps ?? '—' }}</dd>
    </div>
    <div>
      <dt>{{ t('outcome.UNVERIFIED') }}</dt>
      <dd :class="{ warn: unverified }">{{ unverified }}</dd>
    </div>
  </dl>
</template>

<style scoped>
dl {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 15px;
  margin: 18px 0;
}

div {
  padding: 15px 20px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
}

dt {
  color: var(--muted);
  font-size: 12px;
}

dd {
  margin: 4px 0 0;
  font-size: 24px;
  font-weight: bold;
  line-height: 1.25;
}

.ok {
  color: var(--ok-text);
}

.bad {
  color: var(--bad-text);
}

.warn {
  color: var(--warn-text);
}

@media (max-width: 760px) {
  dl {
    grid-template-columns: 1fr 1fr;
    gap: 9px;
  }

  div {
    padding: 11px 15px;
  }
}
</style>
