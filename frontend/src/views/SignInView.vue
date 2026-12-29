<script setup lang="ts">
import { computed, nextTick, ref, useTemplateRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import FailureMessage from '@/components/FailureMessage.vue'
import PasswordField from '@/components/PasswordField.vue'
import ReviewIllustration from '@/components/ReviewIllustration.vue'
import { useSessionStore } from '@/stores/session'

const { t } = useI18n()
const router = useRouter()
const session = useSessionStore()

const loginName = ref('')
const password = ref('')
const incomplete = ref(false)
const loginNameField = useTemplateRef('loginNameField')
const passwordField = useTemplateRef('passwordField')

const loginNameMissing = computed(() => incomplete.value && !loginName.value.trim())
const passwordMissing = computed(() => incomplete.value && !password.value)

async function submit() {
  if (session.pending) return
  const credentials = { loginName: loginName.value.trim(), password: password.value }
  incomplete.value = !credentials.loginName || !credentials.password
  if (incomplete.value) {
    if (credentials.loginName) passwordField.value?.focus()
    else loginNameField.value?.focus()
    return
  }

  password.value = ''
  passwordField.value?.hide()
  if (await session.signIn(credentials)) {
    await router.replace({ name: 'home' })
  } else {
    await nextTick()
    passwordField.value?.focus()
  }
}
</script>

<template>
  <div class="login">
    <div class="intro">
      <div class="kicker">PolicyGapManagement &nbsp;/&nbsp; GRC</div>
      <div class="system">{{ t('app.title') }}</div>
      <h2>{{ t('signIn.headline') }}</h2>
      <p>{{ t('signIn.summary') }}</p>
      <ReviewIllustration class="illustration" />
    </div>
    <form class="signin" novalidate @submit.prevent="submit">
      <h1>{{ t('signIn.title') }}</h1>
      <p>{{ t('signIn.instruction') }}</p>
      <FailureMessage v-if="session.failure" :failure="session.failure" />

      <label for="login-name">{{ t('signIn.loginName') }}</label>
      <input
        id="login-name"
        ref="loginNameField"
        v-model="loginName"
        name="username"
        type="text"
        autocomplete="username"
        autocapitalize="none"
        spellcheck="false"
        required
        :readonly="session.pending"
        :aria-invalid="loginNameMissing"
        aria-describedby="login-name-error"
      />
      <div id="login-name-error" class="error" aria-live="polite">
        {{ loginNameMissing ? t('signIn.loginNameRequired') : '' }}
      </div>

      <label for="password">{{ t('signIn.password') }}</label>
      <PasswordField
        id="password"
        ref="passwordField"
        v-model="password"
        name="password"
        autocomplete="current-password"
        required
        :readonly="session.pending"
        :aria-invalid="passwordMissing"
        aria-describedby="password-error"
      />
      <div id="password-error" class="error" aria-live="polite">
        {{ passwordMissing ? t('signIn.passwordRequired') : '' }}
      </div>

      <button
        type="submit"
        class="primary"
        :disabled="session.pending"
        :aria-busy="session.pending"
      >
        <span v-if="session.pending" class="spinner" aria-hidden="true"></span>
        {{ t(session.pending ? 'signIn.pending' : 'signIn.submit') }}
      </button>
    </form>
  </div>
</template>

<style scoped>
.login {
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

.kicker {
  margin-bottom: 15px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 1.4px;
}

.system {
  margin-bottom: 8px;
  color: #9fe6d9;
  font-weight: 600;
}

.intro h2 {
  font-size: 27px;
  word-break: auto-phrase;
}

.intro p {
  color: #d0ebe9;
  word-break: auto-phrase;
}

.illustration {
  display: block;
  width: 100%;
  margin: 15px auto 0;
}

.signin {
  align-self: center;
  padding: 44px;
}

.error {
  min-height: 22px;
  margin-top: 4px;
  color: var(--bad-text);
  font-size: 12px;
  line-height: 18px;
}

.primary {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  width: 100%;
  margin-top: 14px;
}

@media (max-width: 760px) {
  .login {
    display: block;
    margin: 15px auto;
  }

  .intro,
  .signin {
    padding: 25px;
  }

  .intro h2 {
    font-size: 22px;
  }

  .illustration {
    display: none;
  }
}
</style>
