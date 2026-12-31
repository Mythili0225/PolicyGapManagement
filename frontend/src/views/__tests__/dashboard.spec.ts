import { enableAutoUnmount, flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import ja from '@/locales/ja'
import router from '@/router'
import { http } from '@/services/http'
import { useReviewStore } from '@/stores/reviews'
import { REVIEW_STATUSES, type ReviewStatus } from '@/types/review'

import { FakeBackend, PASSWORD, REVIEWS } from './fakeBackend'

const originalAdapter = http.defaults.adapter
let backend: FakeBackend
let page: VueWrapper

/** Loads the dashboard from scratch, like a reload in the browser. */
async function open(settled = true) {
  page?.unmount()
  await router.push('/setup')
  const pinia = createPinia()
  setActivePinia(pinia)
  await router.push('/home')
  page = mount(App, {
    attachTo: document.body,
    global: { plugins: [pinia, router, createAppI18n()] },
  })
  if (settled) await flushPromises()
}

const path = () => router.currentRoute.value.path
const main = () => page.get('main').text()
const cards = () =>
  page
    .findAll('main dl')[0]!
    .findAll('dd')
    .map((value) => value.text())
const rows = () =>
  page.findAll('tbody tr').map((row) => row.findAll('td').map((cell) => cell.text()))
const devices = () => rows().map((row) => row[2])
const hero = () => page.get('.hero')
const step = () => page.get('[aria-current=step]').text()
const select = (label: string) => page.get<HTMLSelectElement>(`select[aria-label="${label}"]`)

async function choose(label: string, value: string) {
  await select(label).setValue(value)
  await flushPromises()
}

function button(text: string) {
  return page.findAll('button').find((candidate) => candidate.text() === text)!
}

async function click(text: string) {
  await button(text).trigger('click')
  await flushPromises()
}

async function openRow(index: number) {
  await page.findAll('tbody button')[index]!.trigger('click')
  await flushPromises()
}

/** Opens a review and returns, which keeps it selected. */
async function visitRow(index: number) {
  await openRow(index)
  await click('ダッシュボードに戻る')
}

/** Holds the next review lists back until they are released one by one. */
function hold() {
  const waiting: ((index?: number) => void)[] = []
  backend.overrideReviews = (config) =>
    new Promise((resolve) =>
      waiting.push(() => {
        const items = REVIEWS.filter(
          (item) => !config.params.clientRef || item.clientRef === config.params.clientRef,
        )
        const counts = {
          totalDevices: items.length,
          pendingReviews: 0,
          approvedDevices: 0,
          openGaps: 0,
        }
        resolve(backend.answer(config, 200, { counts, items }))
      }),
    )
  return async (index: number) => {
    waiting[index]!()
    await flushPromises()
  }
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

describe('dashboard', () => {
  it('shows the counts and reviews of the backend in Japanese', async () => {
    await open()
    expect(page.get('h1').text()).toBe('ダッシュボード')
    expect(
      page
        .findAll('main dl')[0]!
        .findAll('dt')
        .map((label) => label.text()),
    ).toEqual(['対象端末数', '審査中・未評価', '承認済み', '未解決のギャップ'])
    expect(cards()).toEqual(['3', '2', '1', '3'])
    expect(page.findAll('th').map((header) => header.text())).toEqual([
      '顧客・プロジェクト',
      '社員名',
      '端末ID',
      '適合項目',
      '審査状況',
      '操作',
    ])
    expect(page.get('#review-list').text()).toBe('顧客別の審査状況')
    expect(rows()[0]!.slice(0, 5)).toEqual([
      'Client X プロジェクトX',
      '社員X',
      'PC-X',
      '5/5',
      '承認済み',
    ])
    expect(backend.listed()).toHaveLength(1)
  })

  it('shows counts exactly as received', async () => {
    backend.overrideReviews = async (config) =>
      backend.answer(config, 200, {
        counts: { totalDevices: 40, pendingReviews: 30, approvedDevices: 20, openGaps: 10 },
        items: REVIEWS,
      })
    await open()
    expect(cards()).toEqual(['40', '30', '20', '10'])
  })

  it('shows a dash without a progress bar before the first assessment', async () => {
    await open()
    const cells = page.findAll('tbody tr').map((row) => row.findAll('td')[3]!)
    expect(cells[1]!.text()).toBe('—未評価')
    expect(cells[1]!.find('.progress').exists()).toBe(false)
    expect(cells[0]!.get('i').attributes('style')).toContain('width: 100%')
    expect(cells[2]!.text()).toBe('2/5')
    expect(cells[2]!.get('i').attributes('style')).toContain('width: 40%')
  })

  it.each(REVIEW_STATUSES)('describes status %s in text', async (status: ReviewStatus) => {
    backend.reviews = [{ ...REVIEWS[1]!, status }]
    await open()
    expect(page.get('tbody .pill').text()).toBe(ja.status[status])
    expect(hero().text()).toContain(ja.nextAction[status])
    const steps = {
      REVIEW_REQUIREMENTS: '1 要件',
      READY_TO_ASSESS: '2 端末評価',
      EVIDENCE_NEEDED: '2 端末評価',
      GAPS_FOUND: '3 是正',
      IN_PROGRESS: '3 是正',
      REVIEW_EVIDENCE: '4 証跡確認',
      READY_FOR_APPROVAL: '5 承認',
      APPROVED: '6 報告書',
    }
    expect(step()).toBe(steps[status])
    expect(page.findAll('li.done')).toHaveLength(Number(steps[status][0]) - 1)
  })
})

describe('selected review', () => {
  it('starts with the first review still to be done', async () => {
    await open()
    expect(hero().text()).toContain('Client Y · プロジェクトY')
    expect(hero().text()).toContain('社員Y')
    expect(hero().text()).toContain('PC-Y')
    expect(hero().text()).toContain('要件確認待ち')
    expect(page.findAll('tbody tr')[1]!.classes()).toContain('selected')
  })

  it('keeps the opened review selected after returning', async () => {
    await open()
    await visitRow(0)
    expect(path()).toBe('/home')
    expect(hero().text()).toContain('Client X · プロジェクトX')
    expect(hero().text()).toContain('承認が完了しました')
    expect(step()).toBe('6 報告書')
    expect(page.findAll('tbody tr')[0]!.classes()).toContain('selected')
  })

  it('leads to S03 while the requirements are unconfirmed', async () => {
    await open()
    await click('契約と要件を確認 →')
    expect(path()).toBe('/projects/12')
  })

  it('leads to a later screen as soon as that screen exists', async () => {
    backend.reviews = [{ ...REVIEWS[2]!, status: 'READY_FOR_APPROVAL' }]
    await open()
    expect(button('承認へ進む →').attributes('disabled')).toBeDefined()
    expect(hero().text()).toContain('この画面は準備中です。')
    router.addRoute({
      path: '/test-approval/:reviewId',
      name: 'approval',
      component: { template: '<i />' },
      meta: { menu: true },
    })
    try {
      await open()
      const links = page.findAll('nav a').map((link) => link.attributes('href'))
      expect(links).toEqual([
        '/home',
        '/projects/13',
        '/requirements/13',
        '/devices/13',
        '/gaps/13',
        '/test-approval/13',
      ])
      await click('承認へ進む →')
      expect(path()).toBe('/test-approval/13')
    } finally {
      await router.push('/setup')
      router.removeRoute('approval')
    }
  })
})

describe('menu', () => {
  it('offers the finished screens and marks the others as unavailable', async () => {
    await open()
    const links = page.findAll('nav a')
    expect(links.map((link) => link.text())).toEqual([
      'ダッシュボード',
      '顧客・プロジェクト',
      'セキュリティ要件',
      '配属・端末',
      'ギャップ分析・是正',
    ])
    expect(links[0]!.attributes('aria-current')).toBe('page')
    const others = page.findAll('nav button')
    expect(others.map((entry) => entry.get('span').text().replace('準備中', '').trim())).toEqual([
      '承認・レポート',
      '操作履歴',
    ])
    others.forEach((entry) => {
      expect(entry.attributes('disabled')).toBeDefined()
      expect(entry.text()).toContain('準備中')
    })
    // Evidence review is a dialog of the correction screen.
    expect(page.get('nav').text()).not.toContain('証跡')
  })

  it('is not shown on the sign-in screen', async () => {
    backend.signedIn = false
    await open()
    expect(path()).toBe('/login')
    expect(page.find('nav').exists()).toBe(false)
  })
})

describe('filters', () => {
  it('sends them to the backend and shows its counts', async () => {
    await open()
    await choose('顧客で絞り込む', 'Client Y')
    expect(devices()).toEqual(['PC-Y', 'PC-Z'])
    expect(cards()).toEqual(['2', '2', '0', '3'])
    await choose('審査状況で絞り込む', 'GAPS_FOUND')
    expect(devices()).toEqual(['PC-Z'])
    expect(cards()).toEqual(['1', '1', '0', '3'])
    expect(backend.listed().map((request) => request.params)).toEqual([
      { clientRef: undefined, status: undefined },
      { clientRef: 'Client Y', status: undefined },
      { clientRef: 'Client Y', status: 'GAPS_FOUND' },
    ])
  })

  it('keeps every client selectable while filtered', async () => {
    await open()
    await choose('顧客で絞り込む', 'Client Y')
    const options = select('顧客で絞り込む').findAll('option')
    expect(options.map((option) => option.text())).toEqual(['すべての顧客', 'Client X', 'Client Y'])
  })

  it('clears both at once', async () => {
    await open()
    expect(button('クリア').attributes('disabled')).toBeDefined()
    await choose('顧客で絞り込む', 'Client X')
    await choose('審査状況で絞り込む', 'GAPS_FOUND')
    expect(main()).toContain('条件に一致する審査はありません。')
    expect(cards()).toEqual(['0', '0', '0', '0'])
    expect(page.find('.hero').exists()).toBe(false)
    await click('クリア')
    expect(select('顧客で絞り込む').element.value).toBe('')
    expect(select('審査状況で絞り込む').element.value).toBe('')
    expect(devices()).toHaveLength(3)
    expect(backend.listed()).toHaveLength(4)
  })

  it('returns to the opened review when a filter no longer hides it', async () => {
    await open()
    await visitRow(2)
    await choose('顧客で絞り込む', 'Client X')
    expect(hero().text()).toContain('PC-X')
    await click('クリア')
    expect(hero().text()).toContain('PC-Z')
  })

  it('ignores a late answer to an earlier filter', async () => {
    await open()
    const release = hold()
    await choose('顧客で絞り込む', 'Client X')
    await choose('顧客で絞り込む', 'Client Y')
    await release(1)
    expect(devices()).toEqual(['PC-Y', 'PC-Z'])
    await release(0)
    expect(devices()).toEqual(['PC-Y', 'PC-Z'])
    expect(page.get('.content').attributes('aria-busy')).toBe('false')
  })
})

describe('loading', () => {
  it('says so until the first answer arrives', async () => {
    const release = hold()
    await open(false)
    expect(page.get('main [role=status]').text()).toBe('読み込み中…')
    expect(page.find('table').exists()).toBe(false)
    await flushPromises()
    await release(0)
    expect(page.find('main [role=status]').exists()).toBe(false)
    expect(devices()).toHaveLength(3)
  })

  it('refreshes with the same filters and selection', async () => {
    await open()
    await choose('顧客で絞り込む', 'Client Y')
    await visitRow(1)
    backend.reviews = REVIEWS.map((item) => ({ ...item, status: 'IN_PROGRESS' as const }))
    await click('更新')
    expect(backend.listed().at(-1)!.params).toEqual({ clientRef: 'Client Y', status: undefined })
    expect(rows().map((row) => row[4])).toEqual(['対応中', '対応中'])
    expect(hero().text()).toContain('PC-Z')
  })

  it('cannot be refreshed twice at once', async () => {
    await open()
    const release = hold()
    await click('更新')
    expect(button('更新').attributes('disabled')).toBeDefined()
    expect(page.get('.content').attributes('aria-busy')).toBe('true')
    await release(0)
    expect(button('更新').attributes('disabled')).toBeUndefined()
  })

  it('explains an empty list', async () => {
    backend.reviews = []
    await open()
    expect(main()).toContain('担当する審査はありません。')
    expect(cards()).toEqual(['0', '0', '0', '0'])
    expect(page.find('table').exists()).toBe(false)
  })
})

describe('failures', () => {
  it('replaces the data with a message and recovers on retry', async () => {
    await open()
    backend.overrideReviews = (config) =>
      backend.fail(config, 500, { code: 'SAVE', messageKey: 'M11', traceId: 'abc-123', sql: 'x' })
    await click('更新')
    expect(page.get('main [role=alert]').text()).toContain('abc-123')
    expect(main()).not.toContain('sql')
    expect(page.find('table').exists()).toBe(false)
    expect(page.find('main dl').exists()).toBe(false)
    backend.overrideReviews = null
    await click('再試行')
    expect(page.find('main [role=alert]').exists()).toBe(false)
    expect(devices()).toHaveLength(3)
  })

  it('explains an unreachable backend and an unexpected answer', async () => {
    backend.overrideReviews = async () => {
      throw new AxiosError('Network Error', 'ERR_NETWORK')
    }
    await open()
    expect(page.get('main [role=alert]').text()).toContain('サーバーに接続できません')
    backend.overrideReviews = async (config) => backend.answer(config, 200, '<!doctype html>')
    await click('再試行')
    expect(page.get('main [role=alert]').text()).toContain('予期しない応答')
  })

  it('returns to the sign-in screen when the session has expired', async () => {
    await open()
    await choose('顧客で絞り込む', 'Client Y')
    backend.expireSession()
    await click('更新')
    expect(path()).toBe('/login')
    expect(page.get('[role=alert]').text()).toContain('セッションが切れました')
    expect(page.text()).not.toContain('PC-')
    const store = useReviewStore()
    expect([store.list, store.clients, store.filters.clientRef, store.loading]).toEqual([
      null,
      [],
      '',
      false,
    ])
    await page.get('#login-name').setValue('test_officer')
    await page.get('#password').setValue(PASSWORD)
    await page.get('form').trigger('submit')
    await flushPromises()
    expect(devices()).toHaveLength(3)
  })

  it('forgets every review at sign-out, even if an answer is still on its way', async () => {
    await open()
    const release = hold()
    await click('更新')
    await click('ログアウト')
    await release(0)
    expect(path()).toBe('/login')
    expect(useReviewStore().list).toBeNull()
    expect(page.find('nav').exists()).toBe(false)
  })
})

describe('language', () => {
  it('switches in place and keeps filters and selection', async () => {
    await open()
    await choose('顧客で絞り込む', 'Client Y')
    await visitRow(1)
    await click('English')
    expect(page.get('h1').text()).toBe('Dashboard')
    expect(select('Filter by client').element.value).toBe('Client Y')
    expect(rows()[1]!.slice(0, 5)).toEqual([
      'Client Y Project Z',
      'Employee Z',
      'PC-Z',
      '2/5',
      'Gaps found',
    ])
    expect(hero().text()).toContain('Client Y · Project Z')
    expect(hero().text()).toContain('Assign corrections')
    expect(step()).toBe('3 Correction')
    // Only the switch itself and nothing else stays Japanese.
    expect(page.text().replace('日本語', '')).not.toMatch(/[぀-ヿ一-鿿]/)
    // On entry, after the filter and after returning. Not for the language.
    expect(backend.listed()).toHaveLength(3)
  })

  it('is remembered after a reload', async () => {
    await open()
    await click('English')
    await open()
    expect(document.documentElement.lang).toBe('en')
    expect(page.get('h1').text()).toBe('Dashboard')
    expect(Object.keys({ ...localStorage })).toEqual(['policygapmanagement.language'])
  })
})
