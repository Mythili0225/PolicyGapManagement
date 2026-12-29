import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'
import { useSessionStore } from '@/stores/session'

import { FakeBackend, PASSWORD } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

/** Loads the page from scratch, as a browser does: nothing is left in memory. */
async function open(path: string) {
  page?.unmount()
  await router.push('/setup')
  const pinia = createPinia()
  setActivePinia(pinia)
  await router.push(path)
  page = mount(App, {
    attachTo: document.body,
    global: { plugins: [pinia, router, createAppI18n()] },
  })
  await flushPromises()
}

const path = () => router.currentRoute.value.path
const loginName = () => page.get<HTMLInputElement>('#login-name')
const password = () => page.get<HTMLInputElement>('#password')
const submitButton = () => page.get<HTMLButtonElement>('button[type=submit]')
const alert = () => page.get('[role=alert]').text()

async function button(text: string) {
  await page
    .findAll('button')
    .find((candidate) => candidate.text() === text)!
    .trigger('click')
  await flushPromises()
}

async function fill(name: string, secret: string) {
  await loginName().setValue(name)
  await password().setValue(secret)
}

async function signIn(name = 'test_officer', secret = PASSWORD) {
  await fill(name, secret)
  await page.get('form').trigger('submit')
  await flushPromises()
}

const networkError = async () => {
  throw new AxiosError('Network Error', 'ERR_NETWORK')
}

beforeEach(() => {
  backend = new FakeBackend()
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
})

describe('sign-in screen', () => {
  it('shows the system name, both fields and no demo shortcuts, in Japanese', async () => {
    await open('/login')
    expect(document.documentElement.lang).toBe('ja')
    const text = page.text()
    expect(text).toContain('PolicyGapManagement')
    expect(text).toContain('セキュリティポリシー差異分析システム')
    expect(text).toContain('ログインID')
    expect(text).toContain('パスワード')
    expect(text).not.toMatch(/デモ|demo/i)
    expect(password().element.type).toBe('password')
    expect(submitButton().text()).toBe('ログイン')
  })

  it('switches language in place and keeps the entered values', async () => {
    await open('/login')
    await fill('test_officer', PASSWORD)
    await button('English')
    expect(document.documentElement.lang).toBe('en')
    expect(page.text()).toContain('Security Policy Gap Analysis System')
    expect(submitButton().text()).toBe('Sign in')
    expect(loginName().element.value).toBe('test_officer')
    expect(password().element.value).toBe(PASSWORD)
    await button('日本語')
    expect(submitButton().text()).toBe('ログイン')
    expect(backend.requests).toHaveLength(1)
  })

  it('requires a login ID, and translates the message', async () => {
    await open('/login')
    await signIn('   ', PASSWORD)
    expect(page.get('#login-name-error').text()).toBe('ログインIDを入力してください。')
    expect(page.get('#password-error').text()).toBe('')
    expect(document.activeElement?.id).toBe('login-name')
    await button('English')
    expect(page.get('#login-name-error').text()).toBe('Enter your login ID.')
    await loginName().setValue('x')
    expect(page.get('#login-name-error').text()).toBe('')
    expect(backend.sent('post')).toHaveLength(0)
  })

  it('requires a password, and accepts one made of spaces', async () => {
    await open('/login')
    await signIn('test_officer', '')
    expect(page.get('#password-error').text()).toBe('パスワードを入力してください。')
    expect(document.activeElement?.id).toBe('password')
    expect(backend.sent('post')).toHaveLength(0)
    await signIn('test_officer', '   ')
    expect(backend.sent('post')[0]!.body).toEqual({ loginName: 'test_officer', password: '   ' })
  })

  it('shows and hides the password', async () => {
    await open('/login')
    await password().setValue(PASSWORD)
    await page.get('[aria-label=パスワードを表示]').trigger('click')
    expect(password().element.type).toBe('text')
    expect(password().element.value).toBe(PASSWORD)
    await page.get('[aria-label=パスワードを非表示]').trigger('click')
    expect(password().element.type).toBe('password')
    expect(backend.sent('post')).toHaveLength(0)
  })
})

describe('signing in', () => {
  it('trims only the login ID, sends the CSRF token and opens the dashboard', async () => {
    await open('/login')
    await signIn('  test_officer ')
    expect(backend.sent('post')).toEqual([
      {
        method: 'post',
        url: '/api/v1/session',
        token: 'token-1',
        body: { loginName: 'test_officer', password: PASSWORD },
      },
    ])
    expect(path()).toBe('/home')
    expect(useSessionStore().csrfToken).toBe('token-2')
  })

  it('keeps nothing in browser storage or logs', async () => {
    const log = (['log', 'info', 'warn', 'error', 'debug'] as const).map((level) =>
      vi.spyOn(console, level),
    )
    await open('/login')
    await signIn('test_officer', 'wrong')
    await signIn()
    // Vue Router keeps scroll positions in sessionStorage.
    const stored = JSON.stringify([{ ...localStorage }, { ...sessionStorage }])
    expect(stored).not.toMatch(/made-up|token|officer/i)
    expect(document.cookie).toBe('')
    log.forEach((spy) => {
      expect(spy).not.toHaveBeenCalled()
      spy.mockRestore()
    })
  })

  it('rejects wrong credentials, clears the password and lets the officer retry', async () => {
    await open('/login')
    await button('English')
    await signIn('test_officer', 'wrong')
    expect(alert()).toBe('Sign-in failed or your session expired. Sign in again.')
    expect(path()).toBe('/login')
    expect(loginName().element.value).toBe('test_officer')
    expect(password().element.value).toBe('')
    expect(page.get('#password-error').text()).toBe('')
    expect(submitButton().text()).toBe('Sign in')
    await signIn()
    expect(path()).toBe('/home')
  })

  it('sends one request however often the form is submitted', async () => {
    await open('/login')
    await fill('test_officer', PASSWORD)
    let release!: () => void
    const held = new Promise<void>((resolve) => (release = resolve))
    backend.override.post = async (config) => {
      await held
      return backend.fail(config, 401, { messageKey: 'M01' })
    }
    const form = page.get('form')
    await form.trigger('submit')
    await form.trigger('submit')
    expect(submitButton().element.disabled).toBe(true)
    expect(submitButton().text()).toBe('ログイン中…')
    expect(password().element.value).toBe('')
    await signIn()
    expect(backend.sent('post')).toHaveLength(1)
    release()
    await flushPromises()
    expect(submitButton().element.disabled).toBe(false)
  })

  it('replaces an outdated CSRF token once', async () => {
    await open('/login')
    backend.expireSession()
    await signIn()
    expect(backend.sent('post').map((request) => request.token)).toEqual(['token-1', 'token-2'])
    expect(path()).toBe('/home')
  })

  it('stops after a second 403', async () => {
    await open('/login')
    backend.override.post = (config) => backend.fail(config, 403, { messageKey: 'M02' })
    await signIn()
    expect(backend.sent('post')).toHaveLength(2)
    expect(alert()).toContain('この操作を行う権限がありません')
  })

  it('shows only the error ID of a server failure', async () => {
    await open('/login')
    backend.override.post = (config) =>
      backend.fail(config, 500, {
        code: 'SAVE',
        messageKey: 'M11',
        traceId: 'abc-123',
        message: 'SQL',
      })
    await signIn()
    expect(alert()).toContain('サーバーで予期しないエラーが発生しました')
    expect(alert()).toContain('abc-123')
    expect(alert()).not.toContain('SQL')
  })

  it('explains a timeout', async () => {
    await open('/login')
    backend.override.post = async () => {
      throw new AxiosError('timeout of 10000ms exceeded', 'ECONNABORTED')
    }
    await signIn()
    expect(alert()).toContain('時間内に応答がありませんでした')
  })

  it('explains an unreachable backend and recovers without a reload', async () => {
    backend.override.get = networkError
    await open('/login')
    expect(alert()).toContain('サーバーに接続できません')
    // The Vite proxy answers like this when the backend is stopped.
    backend.override.get = (config) => backend.fail(config, 500, '')
    await signIn()
    expect(alert()).toContain('サーバーに接続できません')
    backend.override = {}
    await signIn()
    expect(path()).toBe('/home')
  })
})

describe('session', () => {
  it('opens the dashboard after a reload while signed in', async () => {
    backend.signedIn = true
    await open('/home')
    expect(path()).toBe('/home')
    await open('/login')
    expect(path()).toBe('/home')
    expect(useSessionStore().csrfToken).toBe('token-1')
  })

  it.each(['/', '/home', '/unknown'])(
    'leads %s to the sign-in screen when signed out',
    async (to) => {
      await open(to)
      expect(path()).toBe('/login')
      expect(page.text()).not.toContain('ダッシュボード')
      expect(page.find('[role=alert]').exists()).toBe(false)
    },
  )

  it('shows the officer in the selected language', async () => {
    backend.signedIn = true
    await open('/home')
    expect(page.get('header').text()).toContain('試験 担当')
    expect(page.get('main').text()).toContain('試験 担当')
    expect(page.get('main').text()).toContain('情報セキュリティ担当者')
    expect(page.get('main').text()).toContain('ダッシュボードは現在開発中です。')
    await button('English')
    expect(page.get('header').text()).toContain('Test Officer')
    expect(page.get('main').text()).toContain('Test Officer')
    expect(page.get('main').text()).toContain('Security Officer')
    expect(page.text()).not.toContain('試験')
  })

  it('returns to the sign-in screen when navigation finds the session expired', async () => {
    backend.signedIn = true
    await open('/home')
    backend.expireSession()
    await router.push('/home?again')
    await flushPromises()
    expect(path()).toBe('/login')
    expect(alert()).toContain('セッションが切れました')
    expect(page.get('header').text()).not.toContain('試験 担当')
    await signIn()
    expect(path()).toBe('/home')
  })

  it('returns to the sign-in screen when any API call finds the session expired', async () => {
    backend.signedIn = true
    await open('/home')
    backend.expireSession()
    await expect(http.get('/api/v1/reviews')).rejects.toThrow('Rejected')
    await flushPromises()
    expect(path()).toBe('/login')
    expect(alert()).toContain('セッションが切れました')
    await signIn()
    expect(path()).toBe('/home')
  })

  it('signs out, forgets the officer and gets a new CSRF token', async () => {
    await open('/login')
    await signIn()
    await button('ログアウト')
    expect(backend.sent('delete').map((request) => request.token)).toEqual(['token-2'])
    expect(backend.signedIn).toBe(false)
    expect(path()).toBe('/login')
    const session = useSessionStore()
    expect(session.officer).toBeNull()
    expect(session.csrfToken).toBe('token-3')
    expect(page.find('[role=alert]').exists()).toBe(false)
    await router.push('/home')
    expect(path()).toBe('/login')
  })

  it('signs out cleanly if the session had already expired', async () => {
    backend.signedIn = true
    await open('/home')
    backend.expireSession()
    await button('ログアウト')
    expect(path()).toBe('/login')
    expect(page.find('[role=alert]').exists()).toBe(false)
  })

  it('stays signed in if signing out could not be confirmed', async () => {
    backend.signedIn = true
    await open('/home')
    backend.override.delete = networkError
    await button('ログアウト')
    expect(path()).toBe('/home')
    expect(alert()).toContain('サーバーに接続できません')
    backend.override = {}
    await button('ログアウト')
    expect(path()).toBe('/login')
  })
})
