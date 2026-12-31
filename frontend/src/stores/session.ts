import { defineStore } from 'pinia'
import { ref } from 'vue'

import { createSession, deleteSession, fetchSession } from '@/services/session'
import type { ApiFailure, Credentials, Officer } from '@/types/session'
import { toApiFailure } from '@/utils/apiFailure'

/** The signed-in officer and the CSRF token. Kept in memory only, never in browser storage. */
export const useSessionStore = defineStore('session', () => {
  const officer = ref<Officer | null>(null)
  const csrfToken = ref<string | null>(null)
  const failure = ref<ApiFailure | null>(null)
  const pending = ref(false)

  function clear() {
    officer.value = null
    csrfToken.value = null
  }

  /** Asks the backend who is signed in. An unknown answer counts as nobody. */
  async function refresh() {
    const wasSignedIn = officer.value !== null
    try {
      const session = await fetchSession()
      officer.value = (session.signedIn && session.officer) || null
      csrfToken.value = session.csrfToken
      failure.value = wasSignedIn && !officer.value ? { key: 'M01' } : null
    } catch (error) {
      clear()
      failure.value = toApiFailure(error)
    }
  }

  /** The backend rejected a request because the session has ended. */
  function expire() {
    clear()
    failure.value = { key: 'M01' }
  }

  /** Returns whether it succeeded. Does nothing while another attempt is running. */
  async function run(action: () => Promise<void>): Promise<boolean> {
    if (pending.value) return false
    pending.value = true
    failure.value = null
    try {
      await action()
      return true
    } catch (error) {
      failure.value = toApiFailure(error)
      return false
    } finally {
      pending.value = false
    }
  }

  async function renewToken() {
    csrfToken.value = (await fetchSession()).csrfToken
    return csrfToken.value
  }

  /**
   * Sends a write. An outdated token, for example after the page was left open, is replaced once. That is
   * safe, because the backend checks the token before it does anything else.
   */
  async function withToken<T>(send: (token: string) => Promise<T>): Promise<T> {
    const token = csrfToken.value ?? (await renewToken())
    try {
      return await send(token)
    } catch (error) {
      if (toApiFailure(error).key !== 'M02') throw error
      return send(await renewToken())
    }
  }

  function signIn(credentials: Credentials) {
    return run(async () => {
      const session = await withToken((token) => createSession(token, credentials))
      officer.value = session.officer
      csrfToken.value = session.csrfToken
    })
  }

  /** If the backend cannot confirm it, the officer stays signed in here too and can try again. */
  function signOut() {
    return run(async () => {
      try {
        await withToken(deleteSession)
      } catch (error) {
        // The session had already ended.
        if (toApiFailure(error).key !== 'M01') throw error
      }
      clear()
    })
  }

  return {
    officer,
    csrfToken,
    failure,
    pending,
    refresh,
    expire,
    signIn,
    signOut,
    withToken,
  }
})
