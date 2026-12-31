<script setup lang="ts">
import { ref, useId } from 'vue'
import { useI18n } from 'vue-i18n'

import type { Scenario } from '@/types/reviewDetail'

/** Stands in for the IT administrator. Looks different from the real steps of a review on purpose. */
const props = defineProps<{ scenarios: Scenario[]; saving: boolean }>()
const emit = defineEmits<{ simulate: [scenario: Scenario] }>()

const { t } = useI18n()
const id = useId()
const scenario = ref(props.scenarios[0]!)
</script>

<template>
  <section class="simulation" :aria-labelledby="id">
    <span class="pill demo">{{ t('gaps.demo') }}</span>
    <h2 :id="id">{{ t('gaps.simulation') }}</h2>
    <p>{{ t('gaps.simulationText') }}</p>
    <fieldset :disabled="saving">
      <legend>{{ t('gaps.scenario') }}</legend>
      <label v-for="option in scenarios" :key="option">
        <input v-model="scenario" type="radio" :name="id" :value="option" />
        {{ t(`gaps.${option}`) }}
      </label>
    </fieldset>
    <div class="buttons">
      <button type="button" :disabled="saving" @click="emit('simulate', scenario)">
        {{ t(saving ? 'gaps.simulating' : 'gaps.simulate') }}
      </button>
    </div>
  </section>
</template>

<style scoped>
.simulation {
  margin-top: 18px;
  padding: 21px 23px;
  border: 2px dashed var(--warn-text);
  border-radius: 14px;
  background: var(--warn-bg);
}

h2 {
  margin-top: 8px;
}

.demo {
  background: var(--warn-text);
  color: white;
}

p {
  color: inherit;
}

fieldset {
  min-width: 0;
  margin: 0;
  padding: 0;
  border: 0;
}

legend {
  padding: 0;
  font-weight: 600;
}

label {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-weight: 400;
}

label input {
  width: auto;
}

@media (max-width: 760px) {
  .simulation {
    padding: 15px;
  }
}
</style>
