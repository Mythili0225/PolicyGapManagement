import { isAxiosError } from 'axios'

import type { ApiFailure } from '@/types/session'

import { toRequestFailure } from './requestFailure'

const MESSAGE_KEYS = ['M01', 'M02', 'M03', 'M04', 'M06', 'M07', 'M08', 'M09', 'M10', 'M11'] as const

/** Keeps only what the officer may see. The error itself can contain the password that was sent. */
export function toApiFailure(error: unknown): ApiFailure {
  const response = isAxiosError(error) ? error.response : undefined
  const body = response?.data as
    { messageKey?: unknown; traceId?: unknown; fields?: unknown } | null | undefined
  // Without a message key, the answer came from a proxy and not from the backend.
  if (!response || typeof body?.messageKey !== 'string') return { key: toRequestFailure(error) }
  const key = MESSAGE_KEYS.find((known) => known === body.messageKey) ?? 'unexpected'
  if (response.status >= 500 && typeof body.traceId === 'string')
    return { key, traceId: body.traceId }
  return Array.isArray(body.fields) ? { key, fields: body.fields.map(String) } : { key }
}

/** Without a clear answer to a write, only the server knows whether it was saved. */
export function toSaveFailure(error: unknown): ApiFailure {
  const failure = toApiFailure(error)
  return failure.key.startsWith('M') ? failure : { key: 'M12' }
}
