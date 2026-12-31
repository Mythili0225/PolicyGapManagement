<script setup lang="ts">
/** Frame of a read-only table inside a panel. The rows come from the screen. */
defineProps<{ label: string; columns: string[] }>()
</script>

<template>
  <div class="scroll">
    <table :aria-label="label">
      <thead>
        <tr>
          <th v-for="column in columns" :key="column" scope="col">{{ column }}</th>
        </tr>
      </thead>
      <tbody>
        <slot />
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.scroll {
  position: relative;
  overflow: auto;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  text-align: left;
}

:slotted(tr) > *,
th {
  padding: 13px 19px;
  border-top: 1px solid #e3ecec;
}

thead th {
  background: #f7f9fa;
  color: #496372;
  font-size: 12px;
  white-space: nowrap;
}

:slotted(tr) small {
  font-weight: 400;
}

:slotted(tr) .pill,
:slotted(tr) .value {
  white-space: nowrap;
}

@media (max-width: 760px) {
  :slotted(tr) > *,
  th {
    padding: 11px 9px;
  }
}
</style>
