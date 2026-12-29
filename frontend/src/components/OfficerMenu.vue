<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import { useSessionStore } from '@/stores/session'
import type { Officer } from '@/types/session'
import { localize } from '@/utils/localize'

const props = defineProps<{ officer: Officer }>()

const { t, locale } = useI18n()
const router = useRouter()
const session = useSessionStore()

const initials = computed(() =>
  props.officer.name.en
    .split(/\s+/)
    .slice(0, 2)
    .map((word) => word.charAt(0).toUpperCase())
    .join(''),
)

async function signOut() {
  if (await session.signOut()) await router.replace({ name: 'login' })
}
</script>

<template>
  <span class="avatar" aria-hidden="true">{{ initials }}</span>
  <div class="identity">
    <b>{{ localize(officer.name, locale) }}</b>
    <small>{{ t(`role.${officer.role}`) }}</small>
  </div>
  <button type="button" :disabled="session.pending" @click="signOut">{{ t('signOut') }}</button>
</template>

<style scoped>
.avatar {
  display: grid;
  place-items: center;
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background: #d9f3eb;
  color: #006059;
  font-weight: bold;
}

@media (max-width: 760px) {
  .avatar,
  .identity {
    display: none;
  }

  /* The button can wrap to a second line on a phone. */
  button {
    margin-left: auto;
  }
}
</style>
