<script setup lang="ts">
/** A titled group of read-only values. */
defineProps<{ title: string; rows: { label: string; value: string }[] }>()
</script>

<template>
  <div class="group">
    <h3>{{ title }}</h3>
    <dl>
      <div v-for="row in rows" :key="row.label">
        <dt>{{ row.label }}</dt>
        <dd>{{ row.value }}</dd>
      </div>
    </dl>
  </div>
</template>

<style scoped>
h3 {
  color: #075c55;
}

dl {
  margin: 8px 0 0;
}

dl > div {
  display: grid;
  grid-template-columns: 45% 1fr;
  gap: 10px;
  padding: 9px 0;
  border-top: 1px solid #e3ecec;
}

dt {
  color: var(--muted);
}

dd {
  margin: 0;
  font-weight: 600;
  overflow-wrap: anywhere;
}
</style>
