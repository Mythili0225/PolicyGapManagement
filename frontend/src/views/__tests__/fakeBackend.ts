import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'

import { http } from '@/services/http'

export const officer = {
  officerId: 7,
  role: 'SECURITY_OFFICER',
  name: { en: 'Test Officer', ja: '試験 担当' },
}

export const PASSWORD = ' made-up password '

interface Request {
  method: string
  url: string
  token: string | undefined
  body: unknown
}

/** Follows the session and CSRF rules of the real backend, in place of the network. */
export class FakeBackend {
  signedIn = false
  token = 'token-1'
  requests: Request[] = []
  /** Set to answer the next requests differently, by method. */
  override: Record<string, (config: InternalAxiosRequestConfig) => Promise<never>> = {}
  private issued = 1

  constructor() {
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

  private answer(config: InternalAxiosRequestConfig, status: number, data: unknown) {
    return { status, data, statusText: '', headers: {}, config }
  }

  private error(config: InternalAxiosRequestConfig, status: number, code: string, key: string) {
    return this.fail(config, status, { code, messageKey: key, traceId: 'trace-1' })
  }

  private async handle(config: InternalAxiosRequestConfig) {
    const method = config.method!
    const token = AxiosHeaders.from(config.headers).get('X-CSRF-TOKEN')?.toString()
    const body = config.data ? JSON.parse(config.data) : undefined
    this.requests.push({ method, url: config.url!, token, body })

    if (this.override[method]) return this.override[method](config)
    if (config.url !== '/api/v1/session') {
      if (!this.signedIn) return this.error(config, 401, 'AUTH', 'M01')
      return this.answer(config, 200, {})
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
