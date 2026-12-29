<script setup lang="ts">
import { ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'

defineOptions({ inheritAttrs: false })

const password = defineModel<string>({ required: true })

const { t } = useI18n()
const visible = ref(false)
const input = useTemplateRef('input')

defineExpose({
  focus: () => input.value?.focus(),
  hide: () => {
    visible.value = false
  },
})
</script>

<template>
  <div class="password">
    <input ref="input" v-model="password" v-bind="$attrs" :type="visible ? 'text' : 'password'" />
    <button
      type="button"
      class="link"
      :aria-label="t(visible ? 'signIn.hidePassword' : 'signIn.showPassword')"
      :title="t(visible ? 'signIn.hidePassword' : 'signIn.showPassword')"
      @click="visible = !visible"
    >
      <svg
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        stroke-width="1.8"
        aria-hidden="true"
      >
        <path d="M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Z" />
        <circle cx="12" cy="12" r="3" />
        <path v-if="visible" d="M4 20 20 4" />
      </svg>
    </button>
  </div>
</template>

<style scoped>
.password {
  position: relative;
}

input {
  padding-right: 50px;
}

/* Edge would otherwise add a second visibility button. */
input::-ms-reveal {
  display: none;
}

button {
  position: absolute;
  top: 50%;
  right: 6px;
  display: grid;
  translate: 0 -50%;
}

svg {
  width: 20px;
  height: 20px;
}
</style>
