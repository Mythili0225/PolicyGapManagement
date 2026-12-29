import type { RequestFailure } from './health'

/** A display name in both languages. The backend always fills in both. */
export interface LocalizedName {
  en: string
  ja: string
}

export interface Officer {
  officerId: number
  role: 'SECURITY_OFFICER'
  name: LocalizedName
}

/** Response of GET /api/v1/session (A01). */
export interface SessionResponse {
  signedIn: boolean
  csrfToken: string
  officer?: Officer
}

export interface Credentials {
  loginName: string
  password: string
}

/** Response of POST /api/v1/session (A02). The token replaces the one used to sign in. */
export interface SignInResponse {
  officer: Officer
  csrfToken: string
}

/** Why a request failed: a message key from the backend, or a problem reaching it. */
export interface ApiFailure {
  key: 'M01' | 'M02' | 'M03' | 'M06' | 'M11' | RequestFailure
  /** Only for unexpected server failures. The same ID is in the backend log. */
  traceId?: string
}
