<script setup lang="ts">
import logo from '@/assets/logo.svg'
</script>

<template>
  <div class="brand">
    <img :src="logo" alt="" />
    PolicyGapManagement
  </div>
</template>

<style scoped>
.brand {
  display: flex;
  align-items: center;
  gap: 8px;
  font: bold 23px Arial;
  letter-spacing: -0.8px;
}

img {
  width: 31px;
  height: 36px;
}

@media (max-width: 760px) {
  .brand {
    font-size: 19px;
  }
}
</style>
