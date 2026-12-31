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

/** M12 comes from the browser: a write may or may not have been saved. */
export type MessageKey =
  'M01' | 'M02' | 'M03' | 'M04' | 'M06' | 'M07' | 'M08' | 'M09' | 'M10' | 'M11' | 'M12'

/** Why a request failed: a message key from the backend, or a problem reaching it. */
export interface ApiFailure {
  key: MessageKey | RequestFailure
  /** Only for unexpected server failures. The same ID is in the backend log. */
  traceId?: string
  /** Only for M04 and M06, if known: the rejected fields, or the codes of rejected controls. */
  fields?: string[]
}
