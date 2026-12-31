import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'
import type { ReviewStatus } from '@/types/review'

import { FakeBackend, REVIEWS } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

/** Loads an address from scratch, like a reload in the browser. */
async function open(address = '/gaps/13') {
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
const notice = () => page.get('.notice').text()
const dialog = () => page.find('dialog')
const simulation = () => page.find('.simulation')
const date = () => page.get<HTMLInputElement>('input[type=date]')
const text = () => page.get<HTMLTextAreaElement>('textarea')
const sent = () => backend.sent('post')
const totals = () => page.findAll('main dl[aria-label] dd').map((value) => value.text())
const table = (label: string) =>
  page
    .findAll(`table[aria-label="${label}"] tbody tr`)
    .map((row) => row.findAll('th, td').map((cell) => cell.text()))
const errors = () =>
  page
    .findAll('main .error')
    .map((error) => error.text())
    .filter(Boolean)

function button(name: string, scope: { findAll: VueWrapper['findAll'] } = page) {
  return scope.findAll('button').find((candidate) => candidate.text() === name)!
}

async function click(name: string, scope?: { findAll: VueWrapper['findAll'] }) {
  await button(name, scope).trigger('click')
  await flushPromises()
}

async function submit() {
  await page.get('main form').trigger('submit')
  await flushPromises()
}

async function fill(dueDate = '2027-01-05', instructions = ' Fix all gaps. ') {
  await date().setValue(dueDate)
  await text().setValue(instructions)
}

async function create() {
  await fill()
  await submit()
  await click('是正依頼を登録', dialog())
}

function status(value: ReviewStatus) {
  backend.reviews = backend.reviews.map((review) =>
    review.reviewId === 13 ? { ...review, status: value } : review,
  )
}

beforeEach(() => {
  localStorage.clear()
  // 31 December in Japan, but still 30 December in UTC.
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-30T16:00:00Z') })
  backend = new FakeBackend()
  backend.signedIn = true
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe('gaps', () => {
  it('shows the review, its totals and only the gaps', async () => {
    await open()
    expect(page.get('h1').text()).toBe('ギャップ分析・是正')
    expect(page.findAll('.summary dd').map((value) => value.text())).toEqual([
      'Client Y',
      'プロジェクトZ',
      '社員Z',
      'PC-Z',
      '2/5',
      '要是正',
    ])
    expect(totals()).toEqual(['5', '2', '3', '0'])
    expect(main()).toContain('契約書バージョン: AGR-13')
    expect(table('未解決のギャップ')).toEqual([
      ['USBストレージ §4.1', '禁止', '許可', 'ギャップ'],
      ['個人用メールへのアップロード §4.2', '禁止', '許可', 'ギャップ'],
      ['画面ロック §4.3', '≤ 5 分', '15 分', 'ギャップ'],
    ])
    expect(page.get('[aria-current=step]').text()).toBe('3 是正')
    expect(page.get('nav [aria-current=page]').text()).toBe('ギャップ分析・是正')
    expect(date().element.value + text().element.value).toBe('')
    expect(errors()).toEqual([])
    expect(simulation().exists()).toBe(false)
    expect(sent()).toEqual([])
  })

  it('is shown in English too', async () => {
    await open()
    await click('English')
    expect(page.get('h1').text()).toBe('Gaps and corrections')
    expect(table('Outstanding gaps')[2]).toEqual(['Screen lock §4.3', '≤ 5 min', '15 min', 'Gap'])
    expect(button('Create correction request').exists()).toBe(true)
    expect(main()).not.toMatch(/[ぁ-んァ-ヶ]/)
  })

  it.each<[ReviewStatus, string, string]>([
    ['REVIEW_REQUIREMENTS', '是正を依頼する前に、端末を評価してください。', '契約と要件を確認 →'],
    ['READY_TO_ASSESS', '是正を依頼する前に、端末を評価してください。', '端末を評価 →'],
    ['EVIDENCE_NEEDED', '是正を依頼する前に、端末を評価してください。', '未確認の設定を登録 →'],
    ['READY_FOR_APPROVAL', '最新の評価にギャップがないため、是正は不要です。', '承認へ進む →'],
    ['APPROVED', 'この審査は承認済みのため、閲覧のみ可能です。', 'レポートを表示 →'],
  ])('offers no correction for %s', async (value, message, next) => {
    const passed = value === 'APPROVED' || value === 'READY_FOR_APPROVAL'
    backend.reviews = [
      { ...REVIEWS[2]!, status: value, passedCount: passed ? 5 : null, openGapCount: 0 },
    ]
    await open()
    expect(notice()).toBe(message)
    expect(page.find('main form').exists()).toBe(false)
    expect(simulation().exists()).toBe(false)
    expect(button(next).exists()).toBe(true)
    if (passed) expect(main()).toContain('最新の評価にギャップはありません。')
    else expect(page.find('main table').exists()).toBe(false)
  })
})

describe('correction request', () => {
  it('asks for a due date and instructions first', async () => {
    await open()
    await submit()
    expect(errors()).toEqual(['対応期限を入力してください。', '依頼内容を入力してください。'])
    expect(document.activeElement).toBe(date().element)
    await fill('2026-12-30', '   ')
    expect(errors()).toEqual(['今日以降の日付を指定してください。', '依頼内容を入力してください。'])
    // Today in Japan.
    await fill('2026-12-31', 'あ'.repeat(1001))
    expect(errors()).toEqual(['1000文字以内で入力してください。', '1001 / 1000文字'])
    await submit()
    expect(document.activeElement).toBe(text().element)
    expect(dialog().exists()).toBe(false)
    await fill('2026-12-31', '😀'.repeat(1000))
    expect(errors()).toEqual([])
    expect(sent()).toEqual([])
  })

  it('is saved once after a confirmation', async () => {
    await open()
    await fill()
    await submit()
    expect(sent()).toEqual([])
    expect(dialog().text()).toContain('端末「PC-Z」')
    expect(
      dialog()
        .findAll('li')
        .map((item) => item.text()),
    ).toEqual(['USBストレージ: 禁止', '個人用メールへのアップロード: 禁止', '画面ロック: ≤ 5 分'])
    expect(dialog().text()).toContain('対応期限: 2027/01/05')
    expect(dialog().text()).toContain('メールや通知は送信されません')
    await click('キャンセル', dialog())
    expect(dialog().exists()).toBe(false)
    expect(text().element.value).toBe(' Fix all gaps. ')
    expect(sent()).toEqual([])

    await submit()
    const save = button('是正依頼を登録', dialog())
    await Promise.all([save.trigger('click'), save.trigger('click')])
    await flushPromises()
    expect(sent()).toHaveLength(1)
    expect(sent()[0]).toMatchObject({
      url: '/api/v1/reviews/13/corrections',
      token: backend.token,
      ifMatch: '"2"',
      body: { runId: 1, ownerTeam: 'IT', dueDate: '2027-01-05', instructions: 'Fix all gaps.' },
    })
    expect(notice()).toContain('是正依頼を登録しました。')
    expect(notice()).toContain('送信されていません')
    expect(document.activeElement).toBe(page.get('.notice').element)
    expect(page.find('main form').exists()).toBe(false)
    expect(main()).toContain('対応中')
    expect(page.findAll('.request dd').map((value) => value.text())).toEqual([
      'CA-80',
      '未完了',
      'IT担当者',
      '2027/01/05',
      'USBストレージ: 禁止、個人用メールへのアップロード: 禁止、画面ロック: 5 分',
    ])
    expect(page.get('.instructions').text()).toBe('Fix all gaps.')
    expect(main()).toContain('IT担当者の回答はまだありません。')
  })

  it('updates the dashboard', async () => {
    await open('/home')
    expect(page.findAll('tbody tr')[2]!.text()).toContain('要是正')
    const before = backend.listed().length
    await router.push('/gaps/13')
    await flushPromises()
    await create()
    expect(backend.listed()).toHaveLength(before + 1)
    await click('ダッシュボードに戻る')
    expect(path()).toBe('/home')
    expect(page.findAll('tbody tr')[2]!.text()).toContain('対応中')
  })

  it('marks an open request as overdue the day after its due date', async () => {
    await open()
    await create()
    vi.setSystemTime(new Date('2027-01-05T14:59:59Z'))
    await open()
    expect(main()).not.toContain('期限超過')
    vi.setSystemTime(new Date('2027-01-05T15:00:00Z'))
    await open()
    expect(main()).toContain('2027/01/05 (期限超過)')
  })

  it('keeps the input and names the field if the backend rejects it', async () => {
    await open()
    backend.overrideCorrection = (config) =>
      backend.fail(config, 422, {
        code: 'REQUEST',
        messageKey: 'M06',
        traceId: 'trace-1',
        fields: ['dueDate'],
      })
    await create()
    expect(page.get('[role=alert]').text()).toBe('入力内容を確認してください。')
    expect(errors()).toEqual(['確認が必要な項目: 対応期限'])
    expect(date().attributes('aria-invalid')).toBe('true')
    expect(text().element.value).toBe(' Fix all gaps. ')
    backend.overrideCorrection = null
    await submit()
    await click('是正依頼を登録', dialog())
    expect(notice()).toContain('是正依頼を登録しました。')
  })

  it('offers the latest version if the review has changed or the outcome is unknown', async () => {
    await open()
    backend.reviews = backend.reviews.map((review) => ({ ...review, revision: 9 }))
    await create()
    expect(page.get('[role=alert]').text()).toContain('審査内容が更新されています')
    await click('最新の内容を読み込む')
    backend.overrideCorrection = async (config) => {
      throw new AxiosError('Timeout', AxiosError.ECONNABORTED, config)
    }
    await create()
    expect(page.get('[role=alert]').text()).toContain('保存の結果を確認できませんでした')
  })
})

describe('simulated IT response', () => {
  beforeEach(async () => {
    await open()
    await create()
  })

  it('is set apart from the review and says that nothing real happens', () => {
    expect(simulation().text()).toContain('デモ専用')
    expect(simulation().text()).toContain('実際の端末の確認や変更は行われず')
    expect(
      simulation()
        .findAll('label')
        .map((option) => option.text()),
    ).toEqual([
      'すべての是正が完了',
      '一部のみ是正（画面ロックが上限を1分超過）',
      '不正な提出（1件のレポートが別の端末 PC-999 のもの）',
    ])
  })

  it('records every correction as done, but accepts nothing', async () => {
    await click('IT対応をシミュレート')
    expect(sent()).toHaveLength(2)
    expect(sent()[1]).toMatchObject({
      url: '/api/v1/corrections/80/simulate',
      token: backend.token,
      ifMatch: '"3"',
      body: { scenario: 'ALL_FIXED' },
    })
    expect(notice()).toContain('証跡の承認、再評価、端末の承認はまだ行われていません')
    expect(simulation().exists()).toBe(false)
    expect(main()).toContain('証跡確認待ち')
    expect(table('IT担当者の回答履歴')).toEqual([['1', '2026/12/30 12:00:00 JST', '確認待ち', '—']])
    expect(main()).toContain('レポート 3 / 3件')
    expect(main()).toContain('架空の証跡')
    expect(table('第1版の証跡').map((row) => row.slice(0, 6))).toEqual([
      ['EV-210', 'USBストレージ', '禁止', '許可', '禁止', 'PC-Z'],
      ['EV-211', '個人用メールへのアップロード', '禁止', '許可', '禁止', 'PC-Z'],
      ['EV-212', '画面ロック', '≤ 5 分', '15 分', '5 分', 'PC-Z'],
    ])
    // The gaps stay open until the officer accepts the evidence in S07.
    expect(totals()).toEqual(['5', '2', '3', '0'])
    expect(button('証跡を確認').attributes('disabled')).toBeUndefined()
  })

  it('can leave the screen lock above its limit', async () => {
    await simulation().findAll('input')[1]!.setValue()
    await click('IT対応をシミュレート')
    expect(sent()[1]!.body).toEqual({ scenario: 'LOCK_6' })
    expect(table('第1版の証跡')[2]![4]).toBe('6 分')
  })

  it('is sent only once', async () => {
    const start = button('IT対応をシミュレート')
    await Promise.all([start.trigger('click'), start.trigger('click')])
    await flushPromises()
    expect(sent()).toHaveLength(2)
  })

  it('can be repeated after a storage failure', async () => {
    backend.overrideSimulation = (config) =>
      backend.fail(config, 503, { code: 'STORAGE', messageKey: 'M10', traceId: 'trace-9' })
    await click('IT対応をシミュレート')
    expect(page.get('[role=alert]').text()).toContain('証跡の保存先を利用できません。')
    expect(page.get('[role=alert]').text()).toContain('trace-9')
    expect(main()).toContain('対応中')
    backend.overrideSimulation = null
    await click('IT対応をシミュレート')
    expect(page.find('[role=alert]').exists()).toBe(false)
    expect(main()).toContain('証跡確認待ち')
  })

  it('reports rejected evidence', async () => {
    backend.overrideSimulation = (config) =>
      backend.fail(config, 409, { code: 'EVIDENCE', messageKey: 'M07', traceId: 'trace-1' })
    await click('IT対応をシミュレート')
    expect(page.get('[role=alert]').text()).toContain('証跡に問題があります。')
  })

  it('is not offered where the demo is off', async () => {
    backend.corrections.get(13)!.request.scenarios = []
    await open()
    expect(simulation().exists()).toBe(false)
    expect(notice()).toBe('IT担当者の対応を待っています。')
  })

  it('keeps returned versions in the history', async () => {
    await click('IT対応をシミュレート')
    const { request } = backend.corrections.get(13)!
    request.history[0] = { ...request.history[0]!, decision: 'RETURNED', returnReason: '別の端末' }
    request.scenarios = ['ALL_FIXED']
    status('IN_PROGRESS')
    await open()
    await click('IT対応をシミュレート')
    expect(table('IT担当者の回答履歴').map((row) => [row[0], row[2], row[3]])).toEqual([
      ['2', '確認待ち', '—'],
      ['1', '差し戻し済み', '別の端末'],
    ])
    expect(table('第2版の証跡')).toHaveLength(3)
  })

  it('asks for a new request if the recheck finds gaps', async () => {
    const saved = backend.corrections.get(13)!
    saved.request = { ...saved.request, runId: 0, status: 'CLOSED', scenarios: [] }
    status('GAPS_FOUND')
    await open()
    expect(notice()).toContain('再評価でギャップが残りました。')
    expect(page.find('main form').exists()).toBe(true)
    expect(page.get('.request h3').text()).toBe('前回の是正依頼')
    expect(main()).toContain('完了')
  })
})

describe('access', () => {
  it.each(['abc', '0', '99'])('shows that review %s is unavailable', async (id) => {
    await open(`/gaps/${id}`)
    expect(page.get('[role=alert]').text()).toContain('指定されたデータが見つかりません。')
    expect(page.find('main form').exists()).toBe(false)
  })

  it('returns to the sign-in screen when the session has ended', async () => {
    await open()
    await fill()
    await submit()
    backend.expireSession()
    await click('是正依頼を登録', dialog())
    expect(path()).toBe('/login')
  })

  it('leads back to the device assessment', async () => {
    await open()
    await click('端末セキュリティ評価に戻る')
    expect(path()).toBe('/devices/13')
  })
})
