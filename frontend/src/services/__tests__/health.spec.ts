import { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { afterEach, describe, expect, it } from 'vitest'

import { toRequestFailure } from '@/utils/requestFailure'

import { fetchHealth } from '../health'
import { http } from '../http'

const originalAdapter = http.defaults.adapter
let requestedUrl: string | undefined

function respond(status: number, data: unknown) {
  http.defaults.adapter = async (config: InternalAxiosRequestConfig) => {
    requestedUrl = config.url
    const response = { status, data, statusText: '', headers: {}, config }
    if (config.validateStatus?.(status)) return response
    throw new AxiosError('Rejected', undefined, config, undefined, response)
  }
}

async function failure() {
  return toRequestFailure(await fetchHealth().catch((error: unknown) => error))
}

afterEach(() => {
  http.defaults.adapter = originalAdapter
})

describe('fetchHealth', () => {
  it('requests a relative URL and returns the status', async () => {
    respond(200, { status: 'UP' })
    expect(await fetchHealth()).toBe('UP')
    expect(requestedUrl).toBe('/actuator/health')
  })

  it('reads the status of an unhealthy backend', async () => {
    respond(503, { status: 'DOWN' })
    expect(await fetchHealth()).toBe('DOWN')
  })

  it('classifies failures', async () => {
    respond(500, '')
    expect(await failure()).toBe('unreachable')
    respond(401, '')
    expect(await failure()).toBe('unexpected')
    respond(200, '<html></html>')
    expect(await failure()).toBe('unexpected')
    http.defaults.adapter = async () => {
      throw new AxiosError('Timeout', 'ECONNABORTED')
    }
    expect(await failure()).toBe('timeout')
  })
})
