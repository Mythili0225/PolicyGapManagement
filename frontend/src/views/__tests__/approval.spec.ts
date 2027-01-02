import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'

import { FakeBackend, REVIEWS } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

type Scope = { findAll: VueWrapper['findAll'] }

async function open(address = '/approval/13') {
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
const notice = () => page.get('.notice')
const alert = () => page.get('main [role=alert]').text()
const dialog = () => page.get('dialog')
const confirmation = () => page.find<HTMLInputElement>('main input[type=checkbox]')
const table = (name: string) =>
  page
    .findAll(`[aria-label="${name}"] tbody tr`)
    .map((row) => row.findAll('th, td').map((cell) => cell.text().replace(/\s+/g, ' ')))
const checks = () => page.findAll('.checks .pill').map((pill) => pill.text())
const approvals = () => backend.sent('post').filter(({ url }) => url.endsWith('/approval'))
const reports = () =>
  backend.requests.filter(({ url }) => url.endsWith('/report')).map(({ params }) => params)

const button = (name: string, scope: Scope = page) =>
  scope.findAll('button').find((candidate) => candidate.text() === name)!
const disabled = (name: string, scope?: Scope) =>
  button(name, scope).attributes('disabled') !== undefined

async function click(name: string, scope?: Scope) {
  await button(name, scope).trigger('click')
  await flushPromises()
}

/** Everything up to the last click of the approval. */
async function ask() {
  await confirmation().setValue(true)
  await click('承認する')
}

async function approve() {
  await ask()
  await click('承認する', dialog())
}

/** Review 13 with its three gaps corrected and the evidence accepted, prepared through the API. */
async function correct() {
  let revision = 2
  const send = (method: 'post' | 'put', url: string, data?: unknown) =>
    http[method](url, data, {
      headers: { 'X-CSRF-TOKEN': 'token-1', 'If-Match': `"${revision++}"` },
    })
  await send('post', '/api/v1/reviews/13/corrections', {
    runId: 1,
    ownerTeam: 'IT',
    dueDate: '2027-01-05',
    instructions: 'Fix.',
  })
  await send('post', '/api/v1/corrections/80/simulate', { scenario: 'ALL_FIXED' })
  for (const id of [210, 211, 212])
    for (const action of ['OPEN', 'REVIEW'])
      await send('put', `/api/v1/evidence/${id}/review`, { action })
  await send('post', '/api/v1/responses/91/accept')
  backend.requests = []
}

/** Review 13 as a device that met every requirement from the start. */
function compliant() {
  backend.reviews = [
    REVIEWS[0]!,
    { ...REVIEWS[2]!, status: 'READY_FOR_APPROVAL', passedCount: 5, openGapCount: 0 },
  ]
}

beforeEach(() => {
  localStorage.clear()
  backend = new FakeBackend()
  backend.signedIn = true
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
  vi.useRealTimers()
  vi.restoreAllMocks()
})

describe('decision', () => {
  it('shows both assessments, the accepted evidence and every condition', async () => {
    await correct()
    await open()
    expect(page.get('h1').text()).toBe('承認・レポート')
    expect(notice().text()).toContain('5項目すべてが要件に適合しています。')
    expect(main()).toContain('AGR-13')
    expect(main()).toContain('社員Z')
    expect(main().replace(/\s+/g, ' ')).toContain('初回評価: 2/5 → 最終評価: 5/5')
    expect(table('初回評価と最終評価')).toEqual([
      ['USBストレージ §4.1', '禁止', '許可 ギャップ', '禁止 適合', 'EV-210'],
      ['個人用メールへのアップロード §4.2', '禁止', '許可 ギャップ', '禁止 適合', 'EV-211'],
      ['画面ロック §4.3', '≤ 5 分', '15 分 ギャップ', '5 分 適合', 'EV-212'],
      ['ディスク暗号化 §4.4', '有効', '有効 適合', '有効 適合', '不要'],
      ['ファイアウォール §4.5', '有効', '有効 適合', '有効 適合', '不要'],
    ])
    const evidence = table('是正したギャップと証跡')
    expect(evidence.map((row) => row.slice(0, 7))).toEqual([
      ['EV-210', 'CA-80', '1', 'USBストレージ', '許可 → 禁止', 'PC-Z', '承認済み'],
      ['EV-211', 'CA-80', '1', '個人用メールへのアップロード', '許可 → 禁止', 'PC-Z', '承認済み'],
      ['EV-212', 'CA-80', '1', '画面ロック', '15 分 → 5 分', 'PC-Z', '承認済み'],
    ])
    expect(evidence[0]![7]).toContain('JST')
    expect(main()).toContain('架空の証跡')
    expect(checks()).toEqual(['達成', '達成', '達成', '達成'])
    // There is no report before the approval.
    expect(button('CSVをダウンロード')).toBeUndefined()
    expect(approvals()).toEqual([])
  })

  it('needs the confirmation and a second click in the dialog', async () => {
    await correct()
    await open()
    expect(confirmation().element.checked).toBe(false)
    expect(disabled('承認する')).toBe(true)
    expect(main()).toContain('承認は取り消せません。')
    await ask()
    expect(dialog().text()).toContain('Client Y')
    expect(dialog().text()).toContain('PC-Z')
    expect(dialog().text()).toContain('5/5')
    expect(dialog().text()).toContain('承認は取り消せません。')
    expect(approvals()).toEqual([])
    await click('キャンセル', dialog())
    expect(page.find('dialog').exists()).toBe(false)
    expect(approvals()).toEqual([])
  })

  it('approves once and then only shows the record', async () => {
    await correct()
    await open()
    await ask()
    const send = button('承認する', dialog())
    void send.trigger('click')
    void send.trigger('click')
    await flushPromises()
    expect(approvals()).toMatchObject([
      { url: '/api/v1/reviews/13/approval', body: { runId: 72, confirmed: true }, ifMatch: '"11"' },
    ])
    // Nothing about the officer or the time is sent.
    expect(Object.keys(approvals()[0]!.body as object).sort()).toEqual(['confirmed', 'runId'])
    expect(notice().text()).toBe('端末審査を承認しました。')
    expect(document.activeElement).toBe(notice().element)
    expect(main()).toContain('試験 担当')
    expect(main()).toContain('2026/12/30 14:00:00 JST')
    expect(page.find('dialog').exists()).toBe(false)
    expect(confirmation().exists()).toBe(false)
    expect(button('承認する')).toBeUndefined()
    expect(button('CSVをダウンロード')).toBeDefined()
    // Generating a report is recorded, so it waits for the officer.
    expect(reports()).toEqual([])
  })

  it('updates the dashboard', async () => {
    await correct()
    backend.reviews = backend.reviews.filter((review) => review.reviewId !== 12)
    await open()
    await approve()
    await click('ダッシュボードに戻る')
    expect(path()).toBe('/home')
    const cards = page.findAll('main dl')[0]!.findAll('dd')
    expect(cards.map((card) => card.text())).toEqual(['2', '0', '2', '0'])
  })

  it('works for a device without corrections', async () => {
    compliant()
    await open()
    expect(main()).toContain('是正依頼はありません。')
    expect(table('初回評価と最終評価').every((row) => row[4] === '不要')).toBe(true)
    await approve()
    expect(notice().text()).toBe('端末審査を承認しました。')
  })

  it('is offered by the menu and the correction screen', async () => {
    await correct()
    await open('/gaps/13')
    await click('承認へ進む →')
    expect(path()).toBe('/approval/13')
    expect(page.get('nav [aria-current=page]').text()).toBe('承認・レポート')
  })
})

describe('not ready', () => {
  it('explains what is missing while gaps remain', async () => {
    await open()
    expect(notice().text()).toBe('是正と証跡の確認後に承認できます。')
    expect(checks()).toEqual(['達成', '未達成', '達成', '未達成'])
    expect(confirmation().exists()).toBe(false)
    expect(button('承認する')).toBeUndefined()
    expect(button('CSVをダウンロード')).toBeUndefined()
  })

  it('handles a review without an assessment', async () => {
    await open('/approval/12')
    expect(notice().text()).toContain('端末がまだ評価されていません。')
    expect(page.find('table').exists()).toBe(false)
    expect(checks()).toEqual(['未達成', '未達成', '未達成', '未達成'])
    expect(confirmation().exists()).toBe(false)
  })

  it('follows the conditions of the backend, not only the status', async () => {
    backend.reviews = [{ ...REVIEWS[2]!, status: 'READY_FOR_APPROVAL' }]
    await open()
    expect(confirmation().exists()).toBe(false)
  })

  it('shows no data of an unknown review', async () => {
    await open('/approval/99')
    expect(alert()).toContain('指定されたデータが見つかりません。')
    expect(page.find('table').exists()).toBe(false)
    expect(button('再試行')).toBeUndefined()
  })
})

describe('failures', () => {
  it('asks for the latest content after someone else changed the review', async () => {
    await correct()
    await open()
    backend.reviews = backend.reviews.map((review) =>
      review.reviewId === 13 ? { ...review, revision: 12 } : review,
    )
    await approve()
    expect(alert()).toContain('審査内容が更新されています。')
    expect(button('CSVをダウンロード')).toBeUndefined()
    await click('最新の内容を読み込む')
    // The officer has to confirm what is on the screen now.
    await flushPromises()
    expect(page.find('main [role=alert]').exists()).toBe(false)
    expect(confirmation().element.checked).toBe(false)
    await approve()
    expect(approvals().at(-1)).toMatchObject({ ifMatch: '"12"' })
    expect(notice().text()).toBe('端末審査を承認しました。')
  })

  it('claims nothing when the answer is lost', async () => {
    await correct()
    await open()
    backend.overrideApproval = (config) =>
      Promise.reject(new AxiosError('timeout', AxiosError.ETIMEDOUT, config))
    await approve()
    expect(page.find('main [role=alert]').exists()).toBe(true)
    expect(notice().text()).not.toBe('端末審査を承認しました。')
    expect(button('CSVをダウンロード')).toBeUndefined()
  })

  it('returns to the sign-in screen when the session has ended', async () => {
    await correct()
    await open()
    await ask()
    backend.expireSession()
    await click('承認する', dialog())
    expect(path()).toBe('/login')
    expect(document.body.textContent).not.toContain('PC-Z')
  })

  it('offers another try when the review cannot be loaded', async () => {
    backend.overrideDetail = (config) =>
      Promise.reject(new AxiosError('offline', AxiosError.ERR_NETWORK, config))
    await open()
    expect(page.find('table').exists()).toBe(false)
    backend.overrideDetail = null
    await click('再試行')
    expect(main()).toContain('PC-Z')
  })
})

describe('report', () => {
  it('is available for an approved review without a second approval', async () => {
    await open('/approval/11')
    expect(notice().text()).toContain('閲覧のみ')
    expect(main()).toContain('試験 担当')
    expect(confirmation().exists()).toBe(false)
    expect(reports()).toEqual([])
    await click('プレビューを表示')
    expect(reports()).toEqual([{ format: 'print', lang: 'ja' }])
    const frame = page.get('main iframe')
    expect(frame.attributes('src')).toMatch(/^blob:/)
    expect(frame.attributes('sandbox')).not.toContain('allow-scripts')
  })

  it('downloads the CSV file in the chosen language', async () => {
    const files: string[] = []
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      files.push(this.download)
    })
    await open('/approval/11')
    await click('CSVをダウンロード')
    await click('English', page.get('.report'))
    await click('CSVをダウンロード')
    expect(reports()).toEqual([
      { format: 'csv', lang: 'ja' },
      { format: 'csv', lang: 'en' },
    ])
    expect(files).toEqual(['compliance-report-11-ja.csv', 'compliance-report-11-en.csv'])
  })

  it('prints once the page is on the screen and does not generate it again', async () => {
    await open('/approval/11')
    await click('印刷・PDF保存')
    expect(reports()).toEqual([{ format: 'print', lang: 'ja' }])
    const frame = page.get<HTMLIFrameElement>('main iframe')
    const print = vi.fn()
    frame.element.contentWindow!.print = print
    await frame.trigger('load')
    expect(print).toHaveBeenCalledTimes(1)
    await click('印刷・PDF保存')
    expect(print).toHaveBeenCalledTimes(2)
    expect(reports()).toHaveLength(1)
  })

  it('replaces the preview when the language changes', async () => {
    await open('/approval/11')
    await click('プレビューを表示')
    const before = page.get('main iframe').attributes('src')
    await click('English', page.get('.report'))
    expect(reports()).toEqual([
      { format: 'print', lang: 'ja' },
      { format: 'print', lang: 'en' },
    ])
    expect(page.get('main iframe').attributes('src')).not.toBe(before)
  })

  it('shows a failure in place of the report', async () => {
    await open('/approval/11')
    backend.overrideReport = (config) =>
      backend.fail(config, 409, { code: 'STATE', messageKey: 'M08', traceId: 'trace-1' })
    await click('プレビューを表示')
    expect(alert()).toContain('この操作は現在の審査状況では実行できません。')
    expect(page.find('main iframe').exists()).toBe(false)
    backend.overrideReport = null
    await click('プレビューを表示')
    expect(page.find('main [role=alert]').exists()).toBe(false)
    expect(page.find('main iframe').exists()).toBe(true)
  })
})

describe('English', () => {
  it('translates the screen and follows it with the report', async () => {
    await open('/approval/11')
    await click('English')
    expect(page.get('h1').text()).toBe('Approval and reports')
    expect(main()).toContain('Test Officer')
    expect(main()).not.toMatch(/[ぁ-んァ-ン]/)
    await click('Show preview')
    expect(reports()).toEqual([{ format: 'print', lang: 'en' }])
  })
})
