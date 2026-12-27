import { isAxiosError } from 'axios'

import type { RequestFailure } from '@/types/health'

export function toRequestFailure(error: unknown): RequestFailure {
  if (!isAxiosError(error)) return 'unexpected'
  if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT') return 'timeout'
  // The Vite proxy answers with a 5xx status when nothing listens on the backend port.
  if (!error.response || error.response.status >= 500) return 'unreachable'
  return 'unexpected'
}
