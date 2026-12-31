import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import type { ReviewSummary } from '@/types/review'
import { fromJstInput, toJstInput } from '@/utils/dateTime'

// The observations of Client B in the Detailed Design, shared with the backend tests.
import observations from '../../../../backend/src/test/resources/sample-data/client-b-observations.json'
import { FakeBackend, REVIEWS } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

/** Loads an address from scratch, like a reload in the browser. */
async function open(address = '/devices/12') {
  page?.unmount()
  await router.push('/setup')
  const pinia = createPinia()
  setActivePinia(pinia)
  await router.push(address)
  page = mount(App, {
    attachTo: document.body,
    global: { plugins: [pinia, router, createAppI18n()] },
  })
  await flushPromises()
}

const path = () => router.currentRoute.value.path
const main = () => page.get('main').text()
const column = (index: number) =>
  page.findAll('tbody tr').map((row) => row.findAll('th, td')[index]!.text())
const results = () => column(3)
const totals = () => page.findAll('main dl[aria-label] dd').map((value) => value.text())
const settings = () => page.findAll('tbody select, tbody input')
const source = () => page.get<HTMLInputElement>('.fields input[type=text]')
const time = () => page.get<HTMLInputElement>('.fields input[type=datetime-local]')
const dialog = () => page.find('dialog')
const notice = () => page.get('.notice').text()
const errors = () =>
  page
    .findAll('main .error')
    .map((error) => error.text())
    .filter(Boolean)
const sent = () => backend.sent('post')

function button(text: string, scope: { findAll: VueWrapper['findAll'] } = page) {
  return scope.findAll('button').find((candidate) => candidate.text() === text)!
}

async function click(text: string, scope?: { findAll: VueWrapper['findAll'] }) {
  await button(text, scope).trigger('click')
  await flushPromises()
}

async function submit() {
  await page.get('form').trigger('submit')
  await flushPromises()
}

async function fill(values: Record<string, string | number> = observations.values) {
  await source().setValue(observations.source)
  await time().setValue(toJstInput(observations.observedAt))
  const entered = Object.values(values)
  for (const [index, field] of settings().entries()) await field.setValue(entered[index]!)
}

async function assess(values?: Record<string, string | number>) {
  await fill(values)
  await submit()
  await click('評価を実行', dialog())
}

const COMPLIANT = { USB: 'BLOCKED', MAIL: 'BLOCKED', LOCK: 5, DISK: 'ENABLED', FIREWALL: 'ENABLED' }

beforeEach(() => {
  localStorage.clear()
  // The sample observation is from 27 December 2026. Only the clock is replaced.
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-30T03:00:00Z') })
  backend = new FakeBackend()
  backend.signedIn = true
  const ready: ReviewSummary = { ...REVIEWS[1]!, status: 'READY_TO_ASSESS', revision: 1 }
  backend.reviews = [REVIEWS[0]!, ready, REVIEWS[2]!]
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe('device assessment', () => {
  it('shows the review and its confirmed requirements, and nothing filled in', async () => {
    await open()
    expect(page.get('h1').text()).toBe('端末セキュリティ評価')
    expect(page.findAll('.summary dd').map((value) => value.text())).toEqual([
      'Client Y',
      'プロジェクトY',
      '社員Y',
      'PC-Y',
      '—未評価',
      '評価待ち',
    ])
    expect(column(0)).toEqual([
      'USBストレージ§4.1',
      '個人用メールへのアップロード§4.2',
      '画面ロック§4.3',
      'ディスク暗号化§4.4',
      'ファイアウォール§4.5',
    ])
    expect(column(1)).toEqual(['禁止', '禁止', '≤以下 5 分', '有効', '有効'])
    expect(settings().map((field) => (field.element as HTMLInputElement).value)).toEqual([
      '',
      '',
      '',
      '',
      '',
    ])
    expect(source().element.value + time().element.value).toBe('')
    expect(results()).toEqual(Array(5).fill('未確認'))
    expect(totals()).toEqual(['5', '—', '—', '5'])
    expect(errors()).toEqual([])
    expect(page.get('[aria-current=step]').text()).toBe('2 端末評価')
    expect(page.get('nav [aria-current=page]').text()).toBe('配属・端末')
  })

  it('marks values as known only together with their source and time', async () => {
    await open()
    await settings()[0]!.setValue('ALLOWED')
    expect(results()[0]).toBe('未確認')
    await source().setValue('IT')
    await time().setValue('2026-12-27T09:00')
    // Comparing is left to the backend.
    expect(results()).toEqual(['未評価', '未確認', '未確認', '未確認', '未確認'])
    expect(totals()).toEqual(['5', '—', '—', '4'])
  })

  it('finds two passes and three gaps for the Client B example', async () => {
    await open()
    await fill()
    await submit()
    expect(sent()).toHaveLength(0)
    expect(
      dialog()
        .findAll('li')
        .map((item) => item.text()),
    ).toEqual([
      '情報源: IT sample',
      '確認日時: 2026/12/27 9:00:00 JST',
      'USBストレージ: 許可',
      '個人用メールへのアップロード: 許可',
      '画面ロック: 15 分',
      'ディスク暗号化: 有効',
      'ファイアウォール: 有効',
    ])
    await click('評価を実行', dialog())
    expect(sent()).toEqual([
      {
        method: 'post',
        url: '/api/v1/reviews/12/runs',
        params: undefined,
        token: backend.token,
        ifMatch: '"1"',
        body: { ...observations, observedAt: '2026-12-27T09:00:00+09:00' },
      },
    ])
    expect(dialog().exists()).toBe(false)
    expect(notice()).toBe('評価が完了しました。3件のギャップが見つかりました。')
    expect(document.activeElement).toBe(page.get('.notice').element)
    expect(results()).toEqual(['ギャップ', 'ギャップ', 'ギャップ', '適合', '適合'])
    expect(column(2)).toEqual(['許可', '許可', '15 分', '有効', '有効'])
    expect(totals()).toEqual(['5', '2', '3', '0'])
    expect(page.findAll('main input, main select')).toHaveLength(0)
    expect(main()).toContain('2/5')
    expect(main()).toContain('要是正')
    expect(main()).toContain('評価日時2026/12/30 9:00:00 JST')
    // S06 does not exist yet.
    expect(button('是正を依頼 →').attributes('disabled')).toBeDefined()
    expect(main()).toContain('この画面は準備中です。')
  })

  it('does not present five passes as an approval', async () => {
    await open()
    await assess(COMPLIANT)
    expect(results()).toEqual(Array(5).fill('適合'))
    expect(totals()).toEqual(['5', '5', '0', '0'])
    expect(notice()).toContain('まだ承認されていません')
    expect(main()).toContain('承認待ち')
    expect(button('承認へ進む →').attributes('disabled')).toBeDefined()
  })

  it('shows the latest result of a corrected review, with the first value', async () => {
    const findings = Object.entries(COMPLIANT).map(([controlCode, value]) => ({
      controlCode: controlCode as keyof typeof COMPLIANT,
      effectiveValue: String(value),
      outcome: 'PASS' as const,
    }))
    const { settings: first } = (await import('./fakeBackend')).detailOf(REVIEWS[2]!)
    const assessedAt = '2026-12-01T00:00:00Z'
    const latestRun = { runId: 9, runNo: 2, assessedAt, passedCount: 5, requiredCount: 5, findings }
    backend.recorded.set(13, { settings: first, latestRun })
    await open('/devices/13')
    expect(column(2)[2]).toBe('5 分 （初回: 15 分）')
    expect(results()).toEqual(Array(5).fill('適合'))
  })

  it.each([
    [11, 'この審査は承認済みのため、閲覧のみ可能です。'],
    [13, '評価は完了しています。登録した設定値は変更できません。'],
  ])('shows assessed review %i as read-only', async (id, text) => {
    await open(`/devices/${id}`)
    expect(notice()).toBe(text)
    expect(page.findAll('main input, main select')).toHaveLength(0)
    expect(button('評価を実行')).toBeUndefined()
    await submit()
    expect(sent()).toHaveLength(0)
    expect(dialog().exists()).toBe(false)
  })

  it('sends the officer to S04 while the requirements are unconfirmed', async () => {
    backend.reviews = REVIEWS
    await open()
    expect(notice()).toBe('端末を評価する前に、セキュリティ要件を確定してください。')
    expect(page.findAll('main input, main select')).toHaveLength(0)
    expect(button('評価を実行')).toBeUndefined()
    await click('セキュリティ要件に戻る')
    expect(path()).toBe('/requirements/12')
  })

  it('refreshes the dashboard', async () => {
    await open('/home')
    await page.findAll('nav a')[3]!.trigger('click')
    await expect.poll(path).toBe('/devices/12')
    await flushPromises()
    const lists = backend.listed().length
    await assess()
    expect(backend.listed()).toHaveLength(lists + 1)
    await page.findAll('nav a')[0]!.trigger('click')
    await expect.poll(path).toBe('/home')
    await flushPromises()
    const row = page.findAll('tbody tr')[1]!.text()
    expect(row).toContain('2/5')
    expect(row).toContain('要是正')
  })

  it('works in English and keeps the input when the language changes', async () => {
    await open()
    await fill()
    await click('English')
    expect(source().element.value).toBe('IT sample')
    expect(page.get('h1').text()).toBe('Device assessment')
    expect(column(1)).toEqual(['Blocked', 'Blocked', '≤At most 5 min', 'Enabled', 'Enabled'])
    await submit()
    await click('Run assessment', dialog())
    expect(notice()).toBe('The assessment is complete. Gaps found: 3.')
    expect(results()).toEqual(['Gap', 'Gap', 'Gap', 'Pass', 'Pass'])
  })
})

describe('drafts', () => {
  it('explains what is missing before anything is sent', async () => {
    await open()
    await submit()
    expect(sent()).toHaveLength(0)
    expect(dialog().exists()).toBe(false)
    expect(errors()).toEqual([
      '情報源を入力してください。',
      '確認日時を入力してください。',
      '設定値を選択してください。',
      '設定値を選択してください。',
      '1以上の整数を入力してください。',
      '設定値を選択してください。',
      '設定値を選択してください。',
      '未確認の項目があります。入力してから評価を実行するか、下書きを保存してください。',
    ])
    expect(document.activeElement).toBe(source().element)
  })

  it('saves a draft, focuses the first open item and completes it later', async () => {
    await open()
    await fill()
    await settings()[4]!.setValue('')
    await click('下書きを保存')
    expect(sent()[0]!.body).toMatchObject({ values: { USB: 'ALLOWED', FIREWALL: null } })
    expect(notice()).toBe('下書きを保存しました。未確認の項目をIT担当者に確認してください。')
    expect(main()).toContain('証跡待ち')
    expect(totals()).toEqual(['5', '—', '—', '1'])
    expect(results()).toEqual(['未評価', '未評価', '未評価', '未評価', '未確認'])
    expect(document.activeElement).toBe(settings()[4]!.element)

    // The draft is still there after a reload.
    await open()
    expect(notice()).toContain('下書きの状態です')
    expect(source().element.value).toBe('IT sample')
    expect(time().element.value).toBe('2026-12-27T09:00')
    expect(settings().map((field) => (field.element as HTMLInputElement).value)).toEqual([
      'ALLOWED',
      'ALLOWED',
      '15',
      'ENABLED',
      '',
    ])
    await settings()[4]!.setValue('ENABLED')
    await submit()
    await click('評価を実行', dialog())
    expect(sent().map((request) => request.ifMatch)).toEqual(['"1"', '"2"'])
    expect(totals()).toEqual(['5', '2', '3', '0'])
  })

  it('sends missing details as empty, never as a default', async () => {
    await open()
    await click('下書きを保存')
    expect(sent()[0]!.body).toEqual({
      source: null,
      observedAt: null,
      values: { USB: null, MAIL: null, LOCK: null, DISK: null, FIREWALL: null },
    })
  })

  it('offers no draft for a complete report', async () => {
    await open()
    expect(button('下書きを保存').attributes('disabled')).toBeUndefined()
    await fill()
    expect(button('下書きを保存').attributes('disabled')).toBeDefined()
  })

  it.each([0, -1, 5.5])('treats a screen lock of %s minutes as unverified', async (minutes) => {
    await open()
    await fill({ ...COMPLIANT, LOCK: minutes })
    await submit()
    expect(dialog().exists()).toBe(false)
    expect(results()[2]).toBe('未確認')
    expect(errors()[0]).toBe('1以上の整数を入力してください。')
    expect(document.activeElement).toBe(settings()[2]!.element)
  })
})

describe('invalid input', () => {
  it('refuses a time in the future, also in a draft', async () => {
    await open()
    await fill()
    // One minute ahead in Japan, whatever the time zone of the browser.
    await time().setValue('2026-12-30T12:01')
    await submit()
    expect(errors()).toEqual(['現在より後の日時は入力できません。', '入力内容を修正してください。'])
    await click('下書きを保存')
    expect(sent()).toHaveLength(0)
    expect(document.activeElement).toBe(time().element)
    await time().setValue('2026-12-30T12:00')
    await submit()
    expect(dialog().exists()).toBe(true)
  })

  it('converts between instants and Japan Standard Time', () => {
    expect(toJstInput('2026-12-31T15:30:00Z')).toBe('2027-01-01T00:30')
    expect(new Date(fromJstInput('2027-01-01T00:30')).toISOString()).toBe(
      '2026-12-31T15:30:00.000Z',
    )
  })
})

describe('failures', () => {
  const reject = (status: number, body: object) => {
    backend.overrideAssessment = (config) =>
      backend.fail(config, status, { traceId: 'trace-1', ...body })
  }

  it('names the fields the backend rejected and keeps the input', async () => {
    reject(422, { code: 'REQUEST', messageKey: 'M06', fields: ['observedAt', 'USB'] })
    await open()
    await assess()
    expect(dialog().exists()).toBe(false)
    expect(page.get('[role=alert]').text()).toBe('入力内容を確認してください。')
    expect(main()).toContain('確認が必要な項目: 確認日時、USBストレージ')
    expect(time().attributes('aria-invalid')).toBe('true')
    expect(settings()[0]!.attributes('aria-invalid')).toBe('true')
    expect(source().element.value).toBe('IT sample')
  })

  it.each([
    [409, 'STALE', 'M09', '審査内容が更新されています'],
    [409, 'STATE', 'M08', '現在の審査状況では実行できません'],
  ])('offers the latest version after %i %s', async (status, code, messageKey, text) => {
    reject(status, { code, messageKey })
    await open()
    await assess()
    expect(page.get('[role=alert]').text()).toContain(text)
    await click('最新の内容を読み込む')
    expect(source().element.value).toBe('')
    expect(page.find('[role=alert]').exists()).toBe(false)
  })

  it('shows the error ID of a server failure', async () => {
    reject(500, { code: 'SAVE', messageKey: 'M11' })
    await open()
    await assess()
    expect(page.get('[role=alert]').text()).toContain('trace-1')
    expect(results()).toEqual(Array(5).fill('未評価'))
  })

  it('does not claim to know the outcome after a timeout', async () => {
    backend.overrideAssessment = async (config) => {
      throw new AxiosError('timeout', AxiosError.ECONNABORTED, config)
    }
    await open()
    await assess()
    expect(page.get('[role=alert]').text()).toContain('保存の結果を確認できませんでした')
  })

  it('returns to the sign-in screen when the session has expired', async () => {
    await open()
    await fill()
    await submit()
    backend.expireSession()
    await click('評価を実行', dialog())
    await expect.poll(path).toBe('/login')
    expect(page.text()).not.toContain('PC-Y')
  })

  it('sends only one request, however often the button is pressed', async () => {
    let release!: () => void
    const held = new Promise<void>((resolve) => (release = resolve))
    backend.overrideAssessment = async (config) => {
      await held
      return backend.fail(config, 409, { code: 'STALE', messageKey: 'M09' })
    }
    await open()
    await assess()
    expect(button('評価中…', dialog()).attributes('disabled')).toBeDefined()
    await click('評価中…', dialog())
    await dialog().trigger('cancel')
    expect(dialog().exists()).toBe(true)
    await useReviewDetailStore().assess({ source: '', observedAt: '', values: COMPLIANT })
    release()
    await flushPromises()
    expect(sent()).toHaveLength(1)
    expect(dialog().exists()).toBe(false)
  })

  it.each(['abc', '0', '99'])('shows that review %s is unavailable', async (id) => {
    await open(`/devices/${id}`)
    expect(main()).toContain('指定されたデータが見つかりません')
    expect(page.find('form').exists()).toBe(false)
  })
})
