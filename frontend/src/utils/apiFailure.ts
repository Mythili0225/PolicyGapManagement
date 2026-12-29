import { isAxiosError } from 'axios'

import type { ApiFailure } from '@/types/session'

import { toRequestFailure } from './requestFailure'

const MESSAGE_KEYS = ['M01', 'M02', 'M03', 'M06', 'M11'] as const

/** Keeps only what the officer may see. The error itself can contain the password that was sent. */
export function toApiFailure(error: unknown): ApiFailure {
  const response = isAxiosError(error) ? error.response : undefined
  const body = response?.data as { messageKey?: unknown; traceId?: unknown } | null | undefined
  // Without a message key, the answer came from a proxy and not from the backend.
  if (!response || typeof body?.messageKey !== 'string') return { key: toRequestFailure(error) }
  const key = MESSAGE_KEYS.find((known) => known === body.messageKey) ?? 'unexpected'
  return response.status >= 500 && typeof body.traceId === 'string'
    ? { key, traceId: body.traceId }
    : { key }
}
