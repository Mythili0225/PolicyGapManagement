<script lang="ts">
/** Line icons from the approved mockup. */
const PATHS = {
  home: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z',
  projects: 'M4 21V3h11v18M15 10h5v11M2 21h20M7 7h5M7 11h5M7 15h5',
  requirements: 'M5 3h14v18H5zM8 8h8M8 12h8M8 16h5',
  devices: 'M3 5h18v12H3zM8 21h8M12 17v4',
  gaps: 'M12 3 2 21h20ZM12 9v5m0 2v2',
  approval: 'M3 3h18v18H3zM6 12l4 4 8-9',
  history: 'M3 12a9 9 0 1 0 2-6L2 9m0-6v6h6m4-3v7l4 2',
}

export type IconName = keyof typeof PATHS
</script>

<script setup lang="ts">
defineProps<{ name: IconName }>()
</script>

<template>
  <svg
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.8"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <path :d="PATHS[name]" />
  </svg>
</template>
