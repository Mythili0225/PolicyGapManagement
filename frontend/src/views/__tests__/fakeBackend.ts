import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'

import { http } from '@/services/http'
import type { ReviewList, ReviewSummary } from '@/types/review'

export const officer = {
  officerId: 7,
  role: 'SECURITY_OFFICER',
  name: { en: 'Test Officer', ja: '試験 担当' },
}

export const PASSWORD = ' made-up password '

/** Made-up reviews: one approved, one not assessed, one with gaps. */
export const REVIEWS: ReviewSummary[] = [
  {
    reviewId: 11,
    clientRef: 'Client X',
    projectRef: 'PRJ-X',
    projectName: { en: 'Project X', ja: 'プロジェクトX' },
    employeeRef: 'EMP-X',
    employeeName: { en: 'Employee X', ja: '社員X' },
    deviceRef: 'PC-X',
    status: 'APPROVED',
    passedCount: 5,
    requiredCount: 5,
    openGapCount: 0,
    revision: 3,
  },
  {
    reviewId: 12,
    clientRef: 'Client Y',
    projectRef: 'PRJ-Y',
    projectName: { en: 'Project Y', ja: 'プロジェクトY' },
    employeeRef: 'EMP-Y',
    employeeName: { en: 'Employee Y', ja: '社員Y' },
    deviceRef: 'PC-Y',
    status: 'REVIEW_REQUIREMENTS',
    passedCount: null,
    requiredCount: 5,
    openGapCount: 0,
    revision: 0,
  },
  {
    reviewId: 13,
    clientRef: 'Client Y',
    projectRef: 'PRJ-Z',
    projectName: { en: 'Project Z', ja: 'プロジェクトZ' },
    employeeRef: 'EMP-Z',
    employeeName: { en: 'Employee Z', ja: '社員Z' },
    deviceRef: 'PC-Z',
    status: 'GAPS_FOUND',
    passedCount: 2,
    requiredCount: 5,
    openGapCount: 3,
    revision: 2,
  },
]

/** The answer of A05 for one of the reviews. Only the first one has an end date. */
export function detailOf(item: ReviewSummary) {
  const { reviewId, status, revision, passedCount, requiredCount, openGapCount, ...assignment } =
    item
  const confirmed = status !== 'REVIEW_REQUIREMENTS'
  return {
    reviewId,
    status,
    revision,
    confirmed,
    confirmedAt: confirmed ? '2026-11-16T15:30:00Z' : null,
    assignment: {
      ...assignment,
      startDate: '2026-12-01',
      endDate: reviewId === 11 ? '2027-03-31' : null,
    },
    policy: {
      policyId: reviewId,
      version: `AGR-${reviewId}`,
      effectiveDate: '2026-11-01',
      rules: ['USB', 'MAIL', 'LOCK', 'DISK', 'FIREWALL'].map((controlCode) => ({ controlCode })),
    },
    settings: [],
    latestRun: passedCount === null ? null : { passedCount, requiredCount, openGapCount },
    request: null,
    evidence: [],
  }
}

interface Request {
  method: string
  url: string
  params: unknown
  token: string | undefined
  body: unknown
}

/** Follows the session and CSRF rules of the real backend, in place of the network. */
export class FakeBackend {
  signedIn = false
  token = 'token-1'
  requests: Request[] = []
  reviews = REVIEWS
  /** Set to answer the next review lists differently. */
  overrideReviews: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next requests differently, by method. */
  override: Record<string, (config: InternalAxiosRequestConfig) => Promise<never>> = {}
  /** Set to answer the next review details differently. */
  overrideDetail: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  private issued = 1

  constructor() {
    // The router scrolls after navigating, which jsdom cannot do.
    window.scrollTo = () => {}
    http.defaults.adapter = (config) => this.handle(config)
  }

  sent(method: string) {
    return this.requests.filter((request) => request.method === method)
  }

  /** What happens on the server when the session times out. */
  expireSession() {
    this.signedIn = false
    this.token = `token-${++this.issued}`
  }

  async fail(config: InternalAxiosRequestConfig, status: number, data: unknown): Promise<never> {
    throw new AxiosError(
      'Rejected',
      undefined,
      config,
      undefined,
      this.answer(config, status, data),
    )
  }

  listed() {
    return this.requests.filter((request) => request.url === '/api/v1/reviews')
  }

  /** Filters and counts like the real backend. */
  private list({ clientRef, status }: { clientRef?: string; status?: string }): ReviewList {
    const items = this.reviews.filter(
      (item) => (!clientRef || item.clientRef === clientRef) && (!status || item.status === status),
    )
    const approved = items.filter((item) => item.status === 'APPROVED')
    const devices = (list: ReviewSummary[]) => new Set(list.map((item) => item.deviceRef)).size
    return {
      counts: {
        totalDevices: devices(items),
        pendingReviews: items.length - approved.length,
        approvedDevices: devices(approved),
        openGaps: items.reduce((sum, item) => sum + item.openGapCount, 0),
      },
      items,
    }
  }

  answer(config: InternalAxiosRequestConfig, status: number, data: unknown) {
    return { status, data, statusText: '', headers: {}, config }
  }

  private error(config: InternalAxiosRequestConfig, status: number, code: string, key: string) {
    return this.fail(config, status, { code, messageKey: key, traceId: 'trace-1' })
  }

  private async handle(config: InternalAxiosRequestConfig) {
    const method = config.method!
    const token = AxiosHeaders.from(config.headers).get('X-CSRF-TOKEN')?.toString()
    const body = config.data ? JSON.parse(config.data) : undefined
    this.requests.push({ method, url: config.url!, params: config.params, token, body })

    if (this.override[method]) return this.override[method](config)
    if (config.url !== '/api/v1/session') {
      if (!this.signedIn) return this.error(config, 401, 'AUTH', 'M01')
      const id = config.url!.match(/^\/api\/v1\/reviews\/(\d+)$/)?.[1]
      if (id) {
        if (this.overrideDetail) return (await this.overrideDetail(config)) as never
        const item = this.reviews.find((review) => review.reviewId === Number(id))
        if (item) return this.answer(config, 200, detailOf(item))
      }
      if (config.url !== '/api/v1/reviews') return this.error(config, 404, 'MISSING', 'M03')
      if (this.overrideReviews) return (await this.overrideReviews(config)) as never
      return this.answer(config, 200, this.list(config.params ?? {}))
    }
    if (method === 'get') {
      const session = { signedIn: this.signedIn, csrfToken: this.token }
      return this.answer(config, 200, this.signedIn ? { ...session, officer } : session)
    }
    if (token !== this.token) {
      return this.signedIn || method === 'post'
        ? this.error(config, 403, 'DENIED', 'M02')
        : this.error(config, 401, 'AUTH', 'M01')
    }
    if (method === 'post') {
      if (body.loginName !== 'test_officer' || body.password !== PASSWORD) {
        return this.error(config, 401, 'AUTH', 'M01')
      }
      this.expireSession()
      this.signedIn = true
      return this.answer(config, 200, { officer, csrfToken: this.token })
    }
    this.expireSession()
    return this.answer(config, 204, '')
  }
}
