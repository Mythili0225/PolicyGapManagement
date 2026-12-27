/** Status values of the Spring Boot health endpoint. */
export type HealthStatus = 'UP' | 'DOWN' | 'OUT_OF_SERVICE' | 'UNKNOWN'

export interface HealthResponse {
  status: HealthStatus
}

export type ConnectionState = 'idle' | 'checking' | 'up' | 'unhealthy' | 'failed'

export type RequestFailure = 'timeout' | 'unreachable' | 'unexpected'
