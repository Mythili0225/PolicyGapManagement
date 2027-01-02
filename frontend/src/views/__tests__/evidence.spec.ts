import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'
import type { Scenario } from '@/types/reviewDetail'

import { FakeBackend } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

type Scope = { findAll: VueWrapper['findAll'] }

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

const main = () => page.get('main').text()
const notice = () => page.get('.notice')
const dialogs = () => page.findAll('dialog')
const panel = () => dialogs()[0]!
/** The question on top of the panel. */
const question = () => dialogs()[1]!
const alert = () => panel().get('[role=alert]').text()
const boxes = () => panel().findAll<HTMLInputElement>('input[type=checkbox]')
const rows = () =>
  panel()
    .findAll('tbody tr')
    .map((row) => row.findAll('th, td').map((cell) => cell.text().replace(/\s+/g, ' ')))
const states = () => rows().map((row) => row[4])
const marks = () =>
  backend
    .sent('put')
    .map(({ url, body, ifMatch }) => [url, (body as { action: string }).action, ifMatch])
const decisions = () => backend.sent('post').filter(({ url }) => url.includes('/responses/'))

const button = (name: string, scope: Scope = page) =>
  scope.findAll('button').find((candidate) => candidate.text() === name)!
const disabled = (name: string, scope: Scope = panel()) =>
  button(name, scope).attributes('disabled') !== undefined

async function click(name: string, scope?: Scope) {
  await button(name, scope).trigger('click')
  await flushPromises()
}

async function view(index: number) {
  await panel().findAll('.view')[index]!.trigger('click')
  await flushPromises()
}

/** jsdom does not load frames, so the test says when the PDF is on the screen. */
async function show() {
  await panel().get('iframe').trigger('load')
  await flushPromises()
}

async function reviewAll() {
  const count = rows().length
  for (let index = 0; index < count; index++) {
    await view(index)
    await show()
    await click('確認済みにする', panel())
    await click('証跡に戻る', panel())
  }
}

/** A correction request of review 13 with a response, prepared through the API. */
async function respond(scenario: Scenario) {
  const send = (url: string, data: unknown, revision: number) =>
    http.post(url, data, { headers: { 'X-CSRF-TOKEN': 'token-1', 'If-Match': `"${revision}"` } })
  await send(
    '/api/v1/reviews/13/corrections',
    { runId: 1, ownerTeam: 'IT', dueDate: '2027-01-05', instructions: 'Fix.' },
    2,
  )
  await send('/api/v1/corrections/80/simulate', { scenario }, 3)
  backend.requests = []
}

async function start(scenario: Scenario = 'ALL_FIXED') {
  await respond(scenario)
  await open()
  await click('証跡を確認')
}

beforeEach(() => {
  localStorage.clear()
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-30T16:00:00Z') })
  backend = new FakeBackend()
  backend.signedIn = true
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
  vi.useRealTimers()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('reports', () => {
  it('lists every report of the latest response as not opened', async () => {
    await start()
    expect(panel().get('h2').text()).toBe('証跡確認')
    expect(panel().text()).toContain('第1版の証跡')
    expect(panel().text()).toContain('確認済み 0 / 3件')
    expect(rows().map((row) => row.slice(0, 5))).toEqual([
      ['EV-210', 'USBストレージ §4.1: 禁止', '許可 → 禁止', 'PC-Z', '未開封'],
      ['EV-211', '個人用メールへのアップロード §4.2: 禁止', '許可 → 禁止', 'PC-Z', '未開封'],
      ['EV-212', '画面ロック §4.3: ≤ 5 分', '15 分 → 5 分', 'PC-Z', '未開封'],
    ])
    expect(boxes().every((box) => box.element.disabled && !box.element.checked)).toBe(true)
    expect(disabled('証跡を承認して再評価')).toBe(true)
    expect(panel().text()).toContain('すべてのレポートを開き、確認済みにしてください。')
    // Looking at the list marks nothing.
    expect(marks()).toEqual([])
  })

  it('shows a report with everything the officer has to compare', async () => {
    await start('LOCK_6')
    await view(2)
    expect(panel().get('h2').text()).toBe('EV-212')
    const values = Object.fromEntries(
      panel()
        .findAll('dl > div')
        .map((row) => [row.get('dt').text(), row.get('dd').text()]),
    )
    expect(values).toEqual({
      証跡ID: 'EV-212',
      回答の版: '1',
      顧客: 'Client Y',
      プロジェクト: 'プロジェクトZ',
      社員名: '社員Z',
      端末ID: 'PC-Z',
      セキュリティ項目: '画面ロック',
      契約条項: 'AGR-13 §4.3',
      要求値: '≤ 5 分',
      変更前の設定値: '15 分',
      変更後の設定値: '6 分',
      確認者: 'Test IT (simulated)',
      確認日時: '2026/12/30 12:00:00 JST',
      確認方法: 'Tried it',
      テスト結果: 'It worked',
    })
    expect(panel().text()).toContain('架空の証跡')
    expect(panel().get('iframe').attributes('src')).toMatch(/^blob:/)
    expect(backend.requests.at(-1)!.url).toBe('/api/v1/evidence/212')
    const links = panel().findAll('a')
    expect(links.map((link) => link.text())).toEqual(['新しいタブで開く', 'ダウンロード'])
    expect(links[0]!.attributes('target')).toBe('_blank')
    expect(links[1]!.attributes('download')).toBe('EV-212.pdf')
  })

  it('records the opening after the display, and the review only on request', async () => {
    await start()
    await view(0)
    expect(marks()).toEqual([])
    expect(disabled('確認済みにする')).toBe(true)
    await show()
    expect(marks()).toEqual([['/api/v1/evidence/210/review', 'OPEN', '"4"']])
    expect(panel().text()).toContain('開封済み・未確認')
    await click('証跡に戻る', panel())
    expect(states()).toEqual(['開封済み・未確認', '未開封', '未開封'])
    expect(document.activeElement).toBe(panel().findAll('.view')[0]!.element)

    // Opening it again records nothing.
    await view(0)
    await show()
    expect(marks()).toHaveLength(1)
    await click('証跡に戻る', panel())

    expect(boxes().map((box) => box.element.disabled)).toEqual([false, true, true])
    await boxes()[0]!.trigger('click')
    await flushPromises()
    expect(marks()[1]).toEqual(['/api/v1/evidence/210/review', 'REVIEW', '"5"'])
    expect(states()).toEqual(['確認済み', '未開封', '未開封'])
    expect(boxes()[0]!.element.checked).toBe(true)
    expect(boxes()[0]!.element.disabled).toBe(true)
    expect(panel().text()).toContain('確認済み 1 / 3件')
    expect(disabled('証跡を承認して再評価')).toBe(true)

    // The marks come from the server, so they survive a reload.
    await open()
    await click('証跡を確認')
    expect(states()).toEqual(['確認済み', '未開封', '未開封'])
  })

  it('counts a new tab or a download as opening where PDFs cannot be shown', async () => {
    vi.stubGlobal('navigator', { ...navigator, pdfViewerEnabled: false, language: 'ja' })
    await start()
    await view(0)
    expect(panel().find('iframe').exists()).toBe(false)
    expect(marks()).toEqual([])
    await panel().findAll('a')[1]!.trigger('click')
    await flushPromises()
    expect(marks()).toHaveLength(1)
  })

  it.each([
    [404, 'MISSING', 'M03', 'このレポートのファイルが見つかりません。'],
    [503, 'STORAGE', 'M10', '証跡の保存先を利用できません。'],
  ])('leaves a report unmarked if its file fails with %s', async (status, code, key, text) => {
    await start()
    backend.overrideFile = (config) =>
      backend.fail(
        config,
        status,
        new Blob([JSON.stringify({ code, messageKey: key, traceId: 'trace-5' })]),
      )
    await view(0)
    await expect.poll(() => panel().text()).toContain(text)
    expect(marks()).toEqual([])
    expect(disabled('確認済みにする')).toBe(true)
    if (status !== 503) return
    expect(panel().text()).toContain('trace-5')
    backend.overrideFile = null
    await click('再試行', panel())
    await show()
    expect(marks()).toHaveLength(1)
  })

  it('reports an outdated copy once and recovers', async () => {
    await start()
    backend.reviews = backend.reviews.map((review) => ({ ...review, revision: 9 }))
    await view(0)
    await show()
    expect(marks()).toHaveLength(1)
    expect(alert()).toContain('審査内容が更新されています。')
    await click('最新の内容を読み込む', panel())
    expect(panel().get('h2').text()).toBe('証跡確認')
    await view(0)
    await show()
    expect(marks()[1]).toEqual(['/api/v1/evidence/210/review', 'OPEN', '"9"'])
    expect(panel().find('[role=alert]').exists()).toBe(false)
  })
})

describe('returning', () => {
  it('needs a reason and waits for a new version', async () => {
    await start('WRONG_DEVICE')
    expect(rows()[0]![3]).toBe('PC-999 端末の不一致')
    await reviewAll()
    expect(panel().text()).toContain('確認済み 3 / 3件')
    expect(disabled('証跡を承認して再評価')).toBe(true)
    expect(panel().text()).toContain('別の端末のレポートが含まれています（EV-210）。')
    await view(0)
    expect(panel().text()).toContain('EV-210は端末「PC-999」のレポートです。')
    await click('証跡に戻る', panel())

    await click('差し戻す', panel())
    expect(question().get('h2').text()).toBe('IT担当者に差し戻す')
    const submit = () => question().get('form').trigger('submit').then(flushPromises)
    await question().get('textarea').setValue('  \n ')
    await submit()
    expect(question().text()).toContain('理由を入力してください。')
    await question().get('textarea').setValue('あ'.repeat(501))
    await submit()
    expect(question().text()).toContain('500文字以内で入力してください。')
    expect(decisions()).toEqual([])

    await question().get('textarea').setValue(' 別の端末です。 ')
    await submit()
    expect(decisions()).toMatchObject([
      { url: '/api/v1/responses/91/return', body: { reason: '別の端末です。' }, ifMatch: '"10"' },
    ])
    expect(dialogs()).toHaveLength(0)
    expect(notice().text()).toContain('証跡をIT担当者に差し戻しました。')
    expect(document.activeElement).toBe(notice().element)
    expect(main()).toContain('差し戻し済み')
    expect(main()).toContain('別の端末です。')
    expect(page.find('.simulation').exists()).toBe(true)

    // The returned version can be read, but no longer changed.
    await click('証跡を見る')
    expect(panel().text()).toContain('レポートの閲覧のみ可能です。')
    expect(button('差し戻す', panel())).toBeUndefined()
    expect(states()).toEqual(['確認済み', '確認済み', '確認済み'])
    await click('閉じる', panel())

    // The next version starts without marks.
    await click('IT対応をシミュレート')
    await click('証跡を確認')
    expect(panel().text()).toContain('第2版の証跡')
    expect(states()).toEqual(['未開封', '未開封', '未開封'])
    expect(disabled('証跡を承認して再評価')).toBe(true)
  })

  it('is possible without reviewing, and can be cancelled', async () => {
    await start()
    await click('差し戻す', panel())
    await click('キャンセル', question())
    expect(dialogs()).toHaveLength(1)
    expect(decisions()).toEqual([])
    expect(disabled('差し戻す')).toBe(false)
  })
})

describe('accepting', () => {
  it('confirms, reassesses and never approves', async () => {
    await start()
    await reviewAll()
    expect(disabled('証跡を承認して再評価')).toBe(false)
    await click('証跡を承認して再評価', panel())
    expect(decisions()).toEqual([])
    expect(question().text()).toContain('端末の承認は行われません。')
    expect(
      question()
        .findAll('li')
        .map((item) => item.text()),
    ).toEqual(['USBストレージ: 禁止', '個人用メールへのアップロード: 禁止', '画面ロック: 5 分'])
    const accept = button('証跡を承認して再評価', question())
    await Promise.all([accept.trigger('click'), accept.trigger('click')])
    await flushPromises()
    expect(decisions()).toHaveLength(1)
    expect(decisions()[0]).toMatchObject({
      url: '/api/v1/responses/91/accept',
      body: undefined,
      ifMatch: '"10"',
    })
    expect(dialogs()).toHaveLength(0)
    expect(notice().text()).toContain('5項目すべてに適合しました。端末はまだ承認されていません。')
    expect(page.findAll('.summary dd').map((value) => value.text())).toContain('5/5')
    expect(main()).toContain('承認待ち')
    expect(main()).toContain('最新の評価にギャップはありません。')
    // The approval is a separate decision on S08.
    expect(disabled('承認へ進む →', page)).toBe(false)
    await click('ダッシュボードに戻る')
    expect(main()).toContain('5/5')
  })

  it('leads to another request if the screen lock is still too long', async () => {
    await start('LOCK_6')
    await reviewAll()
    await click('証跡を承認して再評価', panel())
    await click('証跡を承認して再評価', question())
    expect(notice().text()).toContain('再評価でギャップが残りました。')
    expect(page.findAll('.summary dd').map((value) => value.text())).toContain('4/5')
    expect(page.find('main form').exists()).toBe(true)
    // The report still shows what it replaced, not the result of the recheck.
    const evidence = page.findAll('table[aria-label="第1版の証跡"] tbody tr')
    expect(evidence[2]!.findAll('td')[2]!.text()).toBe('15 分')
    await click('証跡を見る')
    expect(rows()).toHaveLength(3)
    expect(button('証跡を承認して再評価', panel())).toBeUndefined()
    await click('閉じる', panel())

    // The new request covers only the lock, and the earlier reports are not part of it.
    await page.get('input[type=date]').setValue('2027-01-05')
    await page.get('textarea').setValue('Fix the lock.')
    await page.get('main form').trigger('submit')
    await click('是正依頼を登録', panel())
    expect(dialogs()).toHaveLength(0)
    expect(notice().text()).toContain('是正依頼を登録しました。')
    expect(main()).not.toContain('EV-')
    await click('IT対応をシミュレート')
    await click('証跡を確認')
    expect(rows().map((row) => row.slice(0, 3))).toEqual([
      ['EV-210', '画面ロック §4.3: ≤ 5 分', '6 分 → 5 分'],
    ])
  })

  it.each([
    [409, 'EVIDENCE', 'M07', '証跡に問題があります。'],
    [409, 'STATE', 'M08', '現在の審査状況では実行できません。'],
    [500, 'SAVE', 'M11', 'エラーID: trace-1'],
  ])('shows a refusal with %s %s', async (status, code, messageKey, text) => {
    await start()
    await reviewAll()
    backend.overrideDecision = (config) =>
      backend.fail(config, status, { code, messageKey, traceId: 'trace-1' })
    await click('証跡を承認して再評価', panel())
    await click('証跡を承認して再評価', question())
    expect(dialogs()).toHaveLength(1)
    expect(alert()).toContain(text)
    expect(page.findAll('[role=alert]')).toHaveLength(1)
  })

  it('does not guess the result if the connection is lost', async () => {
    await start()
    await reviewAll()
    backend.overrideDecision = async () => {
      throw new AxiosError('Network Error', AxiosError.ERR_NETWORK)
    }
    await click('証跡を承認して再評価', panel())
    await click('証跡を承認して再評価', question())
    expect(alert()).toContain('保存の結果を確認できませんでした。')
  })

  it('blocks a response without a report for every correction', async () => {
    await respond('ALL_FIXED')
    const saved = backend.corrections.get(13)!
    saved.evidence = saved.evidence.slice(1)
    await open()
    await click('証跡を確認')
    await reviewAll()
    expect(disabled('証跡を承認して再評価')).toBe(true)
    expect(panel().text()).toContain('不足しているレポートがあります。')
  })
})

describe('language and session', () => {
  it('is available in English', async () => {
    await start('WRONG_DEVICE')
    await click('English')
    expect(panel().text()).toContain('Evidence review')
    expect(panel().text()).toContain('0 of 3 reviewed')
    expect(panel().text()).toContain('Return the evidence. Another device is named in: EV-210.')
    await view(0)
    expect(panel().text()).toContain('Mark as reviewed')
    expect(panel().text()).toContain('contains English and Japanese')
  })

  it('returns to the sign-in screen when the session has ended', async () => {
    await start()
    backend.expireSession()
    await view(0)
    await expect.poll(() => router.currentRoute.value.path).toBe('/login')
    expect(page.text()).not.toContain('PC-')
  })
})
