import type { HealthResponse, HealthStatus } from '@/types/health'

import { http } from './http'

function isHealthResponse(data: unknown): data is HealthResponse {
  return (
    typeof data === 'object' && data !== null && 'status' in data && typeof data.status === 'string'
  )
}

export async function fetchHealth(): Promise<HealthStatus> {
  const { data } = await http.get<unknown>('/actuator/health', {
    // Spring Boot reports an unhealthy application as 503 with a status in the body.
    validateStatus: (status) => status === 200 || status === 503,
  })
  if (!isHealthResponse(data)) throw new Error('The response is not a health report')
  return data.status
}
