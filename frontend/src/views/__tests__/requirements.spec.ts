import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { http } from '@/services/http'
import { useReviewDetailStore } from '@/stores/reviewDetail'

import { detailOf, FakeBackend, REVIEWS } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

/** Loads an address from scratch, like a reload in the browser. */
async function open(address = '/requirements/12') {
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
const rows = () =>
  page.findAll('tbody tr').map((row) =>
    row
      .findAll('td, th')
      .slice(0, 3)
      .map((cell) => cell.text()),
  )
const values = () =>
  page
    .findAll('tbody select, tbody input')
    .map((field) => (field.element as HTMLInputElement | HTMLSelectElement).value)
const dialog = () => page.find('dialog')
const alerts = () => page.findAll('[role=alert]').map((alert) => alert.text())
const saved = () => backend.sent('put')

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

async function acknowledge() {
  for (const box of page.findAll('input[type=checkbox]')) await box.setValue(true)
}

/** Everything up to the final click in the dialog. */
async function prepare() {
  await acknowledge()
  await submit()
  expect(dialog().exists()).toBe(true)
}

async function confirm() {
  await prepare()
  await click('要件を確定する', dialog())
}

beforeEach(() => {
  localStorage.clear()
  backend = new FakeBackend()
  backend.signedIn = true
})

enableAutoUnmount(afterEach)

afterEach(() => {
  http.defaults.adapter = originalAdapter
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

describe('requirements', () => {
  it('shows the review, the agreement and its five rules', async () => {
    await open()
    expect(page.get('h1').text()).toBe('セキュリティ要件')
    expect(page.findAll('.summary dd').map((value) => value.text())).toEqual([
      'Client Y',
      'プロジェクトY',
      '社員Y',
      'PC-Y',
      '—未評価',
      '要件確認待ち',
    ])
    expect(page.findAll('.agreement dl > div').map((row) => row.text())).toEqual([
      '契約書バージョンAGR-12',
      '適用開始日2026/11/01',
      '確認状況未確定',
    ])
    expect(rows()).toEqual([
      ['§4.1', 'USBストレージ', '= 一致'],
      ['§4.2', '個人用メールへのアップロード', '= 一致'],
      ['§4.3', '画面ロック', '≤ 以下'],
      ['§4.4', 'ディスク暗号化', '= 一致'],
      ['§4.5', 'ファイアウォール', '= 一致'],
    ])
    expect(page.get('[aria-current=step]').text()).toBe('1 要件')
    expect(page.get('nav [aria-current=page]').text()).toBe('セキュリティ要件')
  })

  it('offers only permitted values', async () => {
    await open()
    expect(values()).toEqual(['BLOCKED', 'BLOCKED', '5', 'ENABLED', 'ENABLED'])
    expect(
      page.findAll('tbody select').map((field) => field.findAll('option').map((o) => o.text())),
    ).toEqual([
      ['許可', '禁止'],
      ['許可', '禁止'],
      ['有効', '無効'],
      ['有効', '無効'],
    ])
    expect(page.get('input[type=number]').attributes()).toMatchObject({ min: '1', max: '60' })
  })

  it.each([11, 13])('shows confirmed review %i as read-only', async (id) => {
    await open(`/requirements/${id}`)
    expect(page.findAll('main input, main select')).toHaveLength(0)
    expect(page.findAll('tbody td:last-child').map((cell) => cell.text())).toEqual([
      '禁止',
      '禁止',
      '5 分',
      '有効',
      '有効',
    ])
    expect(main()).toContain('確認状況確定済み')
    expect(main()).toContain('確定日時2026/11/17 0:30:00 JST')
    expect(button('要件を確定する')).toBeUndefined()
    await submit()
    expect(dialog().exists()).toBe(false)
    expect(saved()).toHaveLength(0)
  })

  it('confirms an agreement frozen by another review without changing it', async () => {
    backend.frozen = [12]
    await open()
    expect(page.findAll('tbody input, tbody select')).toHaveLength(0)
    expect(page.get('.notice').text()).toContain('別の審査で確定済み')
    await confirm()
    expect(saved()).toHaveLength(1)
    expect(page.get('.notice').text()).toBe('セキュリティ要件を確定しました。')
  })
})

describe('confirmation', () => {
  it('needs both acknowledgements', async () => {
    await open()
    expect(alerts()).toEqual([])
    await submit()
    expect(dialog().exists()).toBe(false)
    expect(alerts()).toEqual(['確定するには、両方の項目を確認してチェックを入れてください。'])
    await page.findAll('input[type=checkbox]')[0]!.setValue(true)
    await submit()
    expect(dialog().exists()).toBe(false)
    expect(document.activeElement).toBe(page.findAll('input[type=checkbox]')[1]!.element)
    await page.findAll('input[type=checkbox]')[1]!.setValue(true)
    expect(alerts()).toEqual([])
    await submit()
    expect(dialog().exists()).toBe(true)
    expect(saved()).toHaveLength(0)
  })

  it.each(['', '0', '-1', '61', '4.5'])('rejects %j minutes', async (minutes) => {
    await open()
    await page.get('input[type=number]').setValue(minutes)
    await acknowledge()
    await submit()
    expect(dialog().exists()).toBe(false)
    expect(main()).toContain('1～60の整数を入力してください。')
    expect(document.activeElement).toBe(page.get('input[type=number]').element)
    await page.get('input[type=number]').setValue('60')
    expect(main()).not.toContain('1～60')
    await submit()
    expect(dialog().text()).toContain('60 分')
  })

  it('explains the consequences and lists the values', async () => {
    await open()
    await page.get('input[type=number]').setValue('10')
    await prepare()
    expect(dialog().text()).toContain('AGR-12')
    expect(dialog().text()).toContain('このバージョンを使用するすべての審査で')
    expect(
      dialog()
        .findAll('li')
        .map((item) => item.text().replace(/\s+/g, ' ')),
    ).toEqual([
      'USBストレージ: 禁止',
      '個人用メールへのアップロード: 禁止',
      '画面ロック: 10 分（変更前: 5 分）',
      'ディスク暗号化: 有効',
      'ファイアウォール: 有効',
    ])
    await click('キャンセル', dialog())
    expect(dialog().exists()).toBe(false)
    expect(saved()).toHaveLength(0)
    expect(values()[2]).toBe('10')
  })

  it('closes with the Escape key', async () => {
    await open()
    await prepare()
    await dialog().trigger('cancel')
    expect(dialog().exists()).toBe(false)
  })

  it('sends the version, the revision and all values, then shows the result', async () => {
    await open()
    await page.findAll('tbody select')[0]!.setValue('ALLOWED')
    await page.get('input[type=number]').setValue('10')
    await confirm()
    expect(saved()).toEqual([
      {
        method: 'put',
        url: '/api/v1/reviews/12/policy',
        params: undefined,
        token: backend.token,
        ifMatch: '"0"',
        body: {
          version: 'AGR-12',
          effectiveDate: '2026-11-01',
          rules: [
            { controlCode: 'USB', clause: '§4.1', operator: 'EQ', targetValue: 'ALLOWED' },
            { controlCode: 'MAIL', clause: '§4.2', operator: 'EQ', targetValue: 'BLOCKED' },
            { controlCode: 'LOCK', clause: '§4.3', operator: 'LTE', targetValue: '10' },
            { controlCode: 'DISK', clause: '§4.4', operator: 'EQ', targetValue: 'ENABLED' },
            { controlCode: 'FIREWALL', clause: '§4.5', operator: 'EQ', targetValue: 'ENABLED' },
          ],
          assignmentVerified: true,
          requirementsReviewed: true,
        },
      },
    ])
    expect(dialog().exists()).toBe(false)
    expect(page.get('.notice[role=status]').text()).toBe('セキュリティ要件を確定しました。')
    expect(page.findAll('main input, main select')).toHaveLength(0)
    expect(page.findAll('tbody td:last-child').map((cell) => cell.text())).toEqual([
      '許可',
      '禁止',
      '10 分',
      '有効',
      '有効',
    ])
    expect(main()).toContain('確定日時2026/11/17 0:30:00 JST')
    expect(page.get('[aria-current=step]').text()).toBe('2 端末評価')
    // S05 does not exist yet.
    expect(button('端末を評価 →').attributes('disabled')).toBeDefined()
    expect(main()).toContain('この画面は準備中です。')
  })

  it('sends only one request, however often the button is pressed', async () => {
    let release!: () => void
    const held = new Promise<void>((resolve) => (release = resolve))
    backend.overrideConfirmation = async (config) => {
      await held
      const { reviewId, status, revision, policy } = detailOf({
        ...REVIEWS[1]!,
        status: 'READY_TO_ASSESS',
        revision: 1,
      })
      const confirmedAt = '2026-12-30T00:00:00Z'
      return backend.answer(config, 200, { reviewId, status, revision, confirmedAt, policy })
    }
    await open()
    await prepare()
    await click('要件を確定する', dialog())
    expect(button('確定中…', dialog()).attributes('disabled')).toBeDefined()
    expect(button('キャンセル', dialog()).attributes('disabled')).toBeDefined()
    await click('確定中…', dialog())
    await dialog().trigger('cancel')
    expect(dialog().exists()).toBe(true)
    await useReviewDetailStore().confirm({
      targets: { USB: 'BLOCKED', MAIL: 'BLOCKED', LOCK: 5, DISK: 'ENABLED', FIREWALL: 'ENABLED' },
      assignmentVerified: true,
      requirementsReviewed: true,
    })
    release()
    await flushPromises()
    expect(saved()).toHaveLength(1)
    expect(dialog().exists()).toBe(false)
  })

  it('refreshes the dashboard', async () => {
    await open('/home')
    await page.findAll('nav a')[2]!.trigger('click')
    await expect.poll(path).toBe('/requirements/12')
    await flushPromises()
    const lists = backend.listed().length
    await confirm()
    expect(backend.listed()).toHaveLength(lists + 1)
    await page.findAll('nav a')[0]!.trigger('click')
    await expect.poll(path).toBe('/home')
    await flushPromises()
    expect(page.findAll('tbody tr')[1]!.text()).toContain('評価待ち')
    expect(page.get('.hero').text()).toContain('PC-Y')
    expect(button('端末を評価 →').attributes('disabled')).toBeDefined()
  })

  it('renews an outdated security token by itself', async () => {
    await open()
    await prepare()
    backend.token = 'token-2'
    await click('要件を確定する', dialog())
    expect(saved().map((request) => request.token)).toEqual(['token-1', 'token-2'])
    expect(page.get('.notice').text()).toBe('セキュリティ要件を確定しました。')
  })
})

describe('failures', () => {
  it('names the rejected requirements and keeps the input', async () => {
    backend.overrideConfirmation = (config) =>
      backend.fail(config, 422, {
        code: 'POLICY',
        messageKey: 'M04',
        traceId: 'abc',
        fields: ['effectiveDate', 'LOCK', 'assignmentVerified'],
      })
    await open()
    await page.get('input[type=number]').setValue('10')
    await confirm()
    expect(alerts()).toEqual(['契約書バージョンと5項目の要件を確認してください。'])
    expect(main()).toContain('確認が必要な項目: 適用開始日、画面ロック、確認事項')
    expect(page.get('input[type=number]').attributes('aria-invalid')).toBe('true')
    expect(values()[2]).toBe('10')
    // The officer can correct it and try again.
    backend.overrideConfirmation = null
    await submit()
    await click('要件を確定する', dialog())
    expect(page.get('.notice').text()).toBe('セキュリティ要件を確定しました。')
  })

  it('offers to load the latest version after someone else changed the review', async () => {
    await open()
    await prepare()
    backend.reviews = REVIEWS.map((review) =>
      review.reviewId === 12 ? { ...review, status: 'READY_TO_ASSESS', revision: 1 } : review,
    )
    await click('要件を確定する', dialog())
    expect(alerts()).toEqual(['審査内容が更新されています。最新の内容を読み込んでください。'])
    await click('最新の内容を読み込む')
    expect(alerts()).toEqual([])
    expect(main()).toContain('確認状況確定済み')
    expect(page.findAll('main input')).toHaveLength(0)
  })

  it.each([
    ['timeout', () => new AxiosError('timeout', 'ECONNABORTED')],
    ['lost connection', () => new AxiosError('Network Error', 'ERR_NETWORK')],
  ])('does not claim that nothing was saved after a %s', async (_name, error) => {
    backend.overrideConfirmation = async () => {
      throw error()
    }
    await open()
    await confirm()
    expect(alerts()[0]).toContain('保存の結果を確認できませんでした')
    expect(button('最新の内容を読み込む')).toBeDefined()
  })

  it('reports a server failure with its error ID only', async () => {
    backend.overrideConfirmation = (config) =>
      backend.fail(config, 500, { code: 'SAVE', messageKey: 'M11', traceId: 'abc-123', sql: 'x' })
    await open()
    await confirm()
    expect(alerts()[0]).toContain('abc-123')
    expect(main()).not.toContain('sql')
    expect(main()).toContain('未確定')
  })

  it.each(['put', 'agreement'])('leads to sign-in if the session ended (%s)', async (action) => {
    await open()
    await prepare()
    if (action === 'agreement') await click('キャンセル', dialog())
    backend.expireSession()
    await click(
      ...((action === 'put' ? ['要件を確定する', dialog()] : ['契約書を表示']) as [string]),
    )
    expect(path()).toBe('/login')
    expect(alerts()[0]).toContain('セッションが切れました')
    expect(dialog().exists()).toBe(false)
    expect(page.text()).not.toContain('PC-')
  })

  it.each(['abc', '99'])('reports the unavailable review %s', async (id) => {
    await open(`/requirements/${id}`)
    expect(alerts()[0]).toContain('指定されたデータが見つかりません')
    expect(page.find('form').exists()).toBe(false)
    await click('ダッシュボードに戻る')
    expect(path()).toBe('/home')
  })
})

describe('agreement', () => {
  const requested = () =>
    backend.requests.filter((request) => request.url === '/api/v1/reviews/12/agreement')

  it('shows the PDF in the language of the screen, and in the other one', async () => {
    const revoke = vi.spyOn(URL, 'revokeObjectURL')
    await open()
    expect(requested()).toHaveLength(0)
    await click('契約書を表示')
    expect(dialog().get('h2').text()).toBe('契約書 AGR-12')
    const first = dialog().get('iframe').attributes('src')!
    expect(first).toMatch(/^blob:/)
    expect(requested().map((request) => request.params)).toEqual([{ lang: 'ja' }])
    await click('English', dialog())
    expect(requested()[1]!.params).toEqual({ lang: 'en' })
    expect(revoke).toHaveBeenCalledWith(first)
    const second = dialog().get('iframe').attributes('src')
    expect(second).not.toBe(first)
    await click('閉じる', dialog())
    expect(dialog().exists()).toBe(false)
    expect(revoke).toHaveBeenLastCalledWith(second)
  })

  it('offers a new tab and a download where PDFs cannot be shown', async () => {
    vi.stubGlobal('navigator', { ...navigator, pdfViewerEnabled: false, language: 'ja' })
    await open()
    await click('契約書を表示')
    expect(dialog().find('iframe').exists()).toBe(false)
    expect(dialog().text()).toContain('PDFを画面内に表示できません')
    const links = dialog().findAll('a')
    expect(links.map((link) => link.text())).toEqual(['新しいタブで開く', 'ダウンロード'])
    expect(links[1]!.attributes('download')).toBe('AGR-12 ja.pdf')
  })

  it('is available for confirmed reviews, and keeps entered values', async () => {
    await open('/requirements/11')
    await click('契約書を表示')
    expect(dialog().find('iframe').exists()).toBe(true)
    await open()
    await page.get('input[type=number]').setValue('7')
    await click('契約書を表示')
    await click('閉じる', dialog())
    expect(values()[2]).toBe('7')
  })

  it('explains a missing document and recovers from a failure', async () => {
    const fail = (status: number, body: unknown) => {
      backend.overrideAgreement = (config) =>
        backend.fail(config, status, new Blob([JSON.stringify(body)]))
    }
    fail(404, { code: 'MISSING', messageKey: 'M03', traceId: 'x' })
    await open()
    await click('契約書を表示')
    await expect.poll(() => dialog().text()).toContain('文書は登録されていません')
    await click('閉じる', dialog())
    fail(500, { code: 'SAVE', messageKey: 'M11', traceId: 'abc-9' })
    await click('契約書を表示')
    await expect.poll(() => dialog().text()).toContain('abc-9')
    backend.overrideAgreement = null
    await click('再試行', dialog())
    expect(dialog().find('iframe').exists()).toBe(true)
  })
})

describe('navigation and language', () => {
  it('connects S03 and S04', async () => {
    await open('/projects/12')
    await click('セキュリティ要件を確認 →')
    expect(path()).toBe('/requirements/12')
    await click('顧客・プロジェクトに戻る')
    expect(path()).toBe('/projects/12')
  })

  it('keeps entered values and acknowledgements when the language changes', async () => {
    await open()
    await page.findAll('tbody select')[0]!.setValue('ALLOWED')
    await page.get('input[type=number]').setValue('12')
    await page.findAll('input[type=checkbox]')[1]!.setValue(true)
    await click('English')
    expect(page.get('h1').text()).toBe('Security requirements')
    expect(values()).toEqual(['ALLOWED', 'BLOCKED', '12', 'ENABLED', 'ENABLED'])
    expect(
      page.findAll('input[type=checkbox]').map((box) => (box.element as HTMLInputElement).checked),
    ).toEqual([false, true])
    expect(rows()[2]).toEqual(['§4.3', 'Screen lock', '≤ At most'])
    await submit()
    expect(alerts()).toEqual(['Check both statements and tick them to confirm.'])
    await page.findAll('input[type=checkbox]')[0]!.setValue(true)
    await submit()
    expect(dialog().text()).toContain('frozen for every review')
    // Only the switch itself stays Japanese.
    expect(page.text().replace('日本語', '')).not.toMatch(/[぀-ヿ一-鿿]/)
    expect(Object.keys({ ...localStorage })).toEqual(['policygapmanagement.language'])
  })
})
