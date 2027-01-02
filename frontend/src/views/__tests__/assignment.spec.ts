import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'
import { useReviewDetailStore } from '@/stores/reviewDetail'

import { detailOf, FakeBackend, PASSWORD, REVIEWS } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

/** Loads an address from scratch, like a reload in the browser. */
async function open(address: string, settled = true) {
  page?.unmount()
  await router.push('/setup')
  const pinia = createPinia()
  setActivePinia(pinia)
  await router.push(address)
  page = mount(App, {
    attachTo: document.body,
    global: { plugins: [pinia, router, createAppI18n()] },
  })
  if (settled) await flushPromises()
}

const path = () => router.currentRoute.value.path
const main = () => page.get('main').text()
const summary = () => page.findAll('.summary dd').map((value) => value.text())
const details = () =>
  page.findAll('.group').map((group) => ({
    title: group.get('h3').text(),
    rows: group
      .findAll('dl > div')
      .map((row) => `${row.get('dt').text()}: ${row.get('dd').text()}`),
  }))
const requested = () =>
  backend.requests.map((request) => request.url).filter((url) => /\d$/.test(url))

function button(text: string) {
  return page.findAll('button').find((candidate) => candidate.text() === text)!
}

async function click(text: string) {
  await button(text).trigger('click')
  await flushPromises()
}

beforeEach(() => {
  localStorage.clear()
  backend = new FakeBackend()
  backend.signedIn = true
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
})

describe('clients and projects', () => {
  it('shows an approved review as read-only', async () => {
    await open('/projects/11')
    expect(page.get('h1').text()).toBe('顧客・プロジェクト')
    expect(summary()).toEqual(['Client X', 'プロジェクトX', '社員X', 'PC-X', '5/5', '承認済み'])
    expect(details()).toEqual([
      { title: '顧客情報', rows: ['顧客: Client X'] },
      {
        title: 'プロジェクト情報',
        rows: [
          'プロジェクトID: PRJ-X',
          'プロジェクト名: プロジェクトX',
          '配属開始日: 2026/12/01',
          '配属終了日: 2027/03/31',
        ],
      },
      { title: '社員情報', rows: ['社員番号: EMP-X', '社員名: 社員X'] },
      { title: '端末情報', rows: ['端末ID: PC-X'] },
      {
        title: '契約情報',
        rows: [
          '契約書バージョン: AGR-11',
          '適用開始日: 2026/11/01',
          'セキュリティ要件数: 5',
          '確認状況: 確認済み',
          // 15:30 UTC is already the next day in Japan.
          '確認日時: 2026/11/17 0:30:00 JST',
        ],
      },
    ])
    expect(page.get('.notice').text()).toBe('この審査は承認済みのため、閲覧のみ可能です。')
    expect(page.get('[aria-current=step]').text()).toBe('6 報告書')
  })

  it('shows an unconfirmed review without an assessment or an end date', async () => {
    await open('/projects/12')
    expect(summary()).toEqual([
      'Client Y',
      'プロジェクトY',
      '社員Y',
      'PC-Y',
      '—未評価',
      '要件確認待ち',
    ])
    expect(main()).toContain('配属終了日未設定')
    expect(main()).toContain('確認状況未確認')
    expect(main()).not.toContain('確認日時')
    expect(page.get('.notice').text()).toContain('プロジェクト管理者に連絡してください')
    expect(page.get('[aria-current=step]').text()).toBe('1 要件')
  })

  it.each([11, 12])('offers no way to change review %i', async (id) => {
    await open(`/projects/${id}`)
    expect(page.findAll('main input, main select, main textarea, main form')).toHaveLength(0)
    expect(page.findAll('main button').map((entry) => entry.text())).toEqual([
      'ダッシュボードに戻る',
      'セキュリティ要件を確認 →',
    ])
    expect(button('セキュリティ要件を確認 →').attributes('disabled')).toBeUndefined()
    expect(new Set(backend.requests.map((request) => request.method))).toEqual(new Set(['get']))
  })
})

describe('navigation', () => {
  it('opens a review from the dashboard, and returns with the same filter and selection', async () => {
    await open('/home')
    await page.get('select[aria-label="顧客で絞り込む"]').setValue('Client Y')
    await flushPromises()
    await page.findAll('tbody button')[1]!.trigger('click')
    await flushPromises()
    expect(path()).toBe('/projects/13')
    expect(page.findAll('nav a').map((link) => link.attributes('href'))).toEqual([
      '/home',
      '/projects/13',
      '/requirements/13',
      '/devices/13',
      '/gaps/13',
      '/approval/13',
    ])
    expect(page.get('nav [aria-current=page]').text()).toBe('顧客・プロジェクト')
    await click('ダッシュボードに戻る')
    expect(path()).toBe('/home')
    expect(page.get<HTMLSelectElement>('select').element.value).toBe('Client Y')
    expect(page.findAll('tbody tr')).toHaveLength(2)
    expect(page.get('.hero').text()).toContain('PC-Z')
  })

  it('follows the back button to the dashboard and between reviews', async () => {
    await open('/home')
    await router.push('/projects/11')
    await router.push('/projects/12')
    await flushPromises()
    expect(summary()[3]).toBe('PC-Y')
    router.back()
    await expect.poll(path).toBe('/projects/11')
    await flushPromises()
    expect(summary()[3]).toBe('PC-X')
    router.back()
    await expect.poll(path).toBe('/home')
    await flushPromises()
    expect(page.get('.hero').text()).toContain('PC-X')
  })

  it('opens directly from an address, with a working menu', async () => {
    await open('/projects/13')
    expect(summary()[3]).toBe('PC-Z')
    expect(requested()).toEqual(['/api/v1/reviews/13'])
    await page.findAll('nav a')[0]!.trigger('click')
    await expect.poll(path).toBe('/home')
    await flushPromises()
    expect(page.get('.hero').text()).toContain('PC-Z')
  })

  it.each(['0', '-1', 'abc', '1.5', '012'])('rejects the ID %s without a request', async (id) => {
    await open(`/projects/${id}`)
    expect(page.get('[role=alert]').text()).toContain('指定されたデータが見つかりません')
    expect(requested()).toEqual([])
    expect(button('再試行')).toBeUndefined()
    await click('ダッシュボードに戻る')
    expect(path()).toBe('/home')
  })

  it('leads an address without an ID to the dashboard', async () => {
    await open('/projects')
    expect(path()).toBe('/home')
  })
})

describe('loading and failures', () => {
  it('says so while loading', async () => {
    let release!: () => void
    const held = new Promise<void>((resolve) => (release = resolve))
    backend.overrideDetail = async (config) => {
      await held
      return backend.answer(config, 200, detailOf(REVIEWS[0]!))
    }
    await open('/projects/11')
    expect(page.get('main [role=status]').text()).toBe('読み込み中…')
    expect(page.find('.summary').exists()).toBe(false)
    release()
    await flushPromises()
    expect(page.find('main [role=status]').exists()).toBe(false)
    expect(summary()[0]).toBe('Client X')
  })

  it('ignores a late answer for the review opened before', async () => {
    const releases: (() => void)[] = []
    backend.overrideDetail = (config) =>
      new Promise((resolve) =>
        releases.push(() =>
          resolve(
            backend.answer(
              config,
              200,
              detailOf(REVIEWS.find((item) => config.url!.endsWith(`/${item.reviewId}`))!),
            ),
          ),
        ),
      )
    await open('/projects/11')
    await router.push('/projects/12')
    await flushPromises()
    releases[1]!()
    await flushPromises()
    releases[0]!()
    await flushPromises()
    expect(summary()[3]).toBe('PC-Y')
  })

  it('reports a review that does not exist or belongs to someone else', async () => {
    await open('/projects/99')
    expect(page.get('[role=alert]').text()).toContain('指定されたデータが見つかりません')
    expect(page.find('.summary').exists()).toBe(false)
    expect(button('再試行')).toBeUndefined()
  })

  it('never keeps the previous review on screen after a failure', async () => {
    await open('/projects/11')
    await router.push('/projects/99')
    await flushPromises()
    expect(main()).not.toContain('PC-X')
  })

  it('recovers from a server failure and a lost connection', async () => {
    backend.overrideDetail = (config) =>
      backend.fail(config, 500, { code: 'SAVE', messageKey: 'M11', traceId: 'abc-123', sql: 'x' })
    await open('/projects/11')
    expect(page.get('[role=alert]').text()).toContain('abc-123')
    expect(main()).not.toContain('sql')
    backend.overrideDetail = async () => {
      throw new AxiosError('Network Error', 'ERR_NETWORK')
    }
    await click('再試行')
    expect(page.get('[role=alert]').text()).toContain('サーバーに接続できません')
    backend.overrideDetail = null
    await click('再試行')
    expect(page.find('[role=alert]').exists()).toBe(false)
    expect(summary()[0]).toBe('Client X')
  })

  it('returns to the sign-in screen when the session has expired', async () => {
    await open('/projects/11')
    backend.expireSession()
    await router.push('/projects/12')
    await flushPromises()
    expect(path()).toBe('/login')
    expect(page.get('[role=alert]').text()).toContain('セッションが切れました')
    expect(page.text()).not.toContain('PC-')
    expect(useReviewDetailStore().review).toBeNull()
    await page.get('#login-name').setValue('test_officer')
    await page.get('#password').setValue(PASSWORD)
    await page.get('form').trigger('submit')
    await flushPromises()
    expect(path()).toBe('/home')
  })

  it('forgets the review at sign-out', async () => {
    await open('/projects/11')
    await click('ログアウト')
    expect(path()).toBe('/login')
    expect(useReviewDetailStore().review).toBeNull()
  })
})

describe('language', () => {
  it('switches in place, and is remembered after a reload', async () => {
    await open('/projects/11')
    await click('English')
    expect(page.get('h1').text()).toBe('Clients and projects')
    expect(summary()).toEqual(['Client X', 'Project X', 'Employee X', 'PC-X', '5/5', 'Approved'])
    expect(main()).toContain('Agreement versionAGR-11')
    // Only the switch itself stays Japanese.
    expect(page.text().replace('日本語', '')).not.toMatch(/[぀-ヿ一-鿿]/)
    expect(path()).toBe('/projects/11')
    expect(requested()).toHaveLength(1)
    await open('/projects/12')
    expect(page.get('h1').text()).toBe('Clients and projects')
    expect(page.get('.notice').text()).toContain('contact the project manager')
    expect(Object.keys({ ...localStorage })).toEqual(['policygapmanagement.language'])
  })
})
