import type { Credentials, SessionResponse, SignInResponse } from '@/types/session'

import { http } from './http'

export const SESSION_URL = '/api/v1/session'

const csrf = (token: string) => ({ headers: { 'X-CSRF-TOKEN': token } })

/** A01. Also supplies the CSRF token that every write needs. */
export async function fetchSession(): Promise<SessionResponse> {
  const { data } = await http.get<SessionResponse>(SESSION_URL)
  if (typeof data.csrfToken !== 'string') throw new Error('The response is not a session')
  return data
}

/** A02 */
export async function createSession(token: string, credentials: Credentials) {
  return (await http.post<SignInResponse>(SESSION_URL, credentials, csrf(token))).data
}

/** A03 */
export async function deleteSession(token: string): Promise<void> {
  await http.delete(SESSION_URL, csrf(token))
}
