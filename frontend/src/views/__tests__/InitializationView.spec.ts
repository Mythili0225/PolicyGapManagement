import { flushPromises, mount } from '@vue/test-utils'
import { AxiosError } from 'axios'
import { createPinia } from 'pinia'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import App from '@/App.vue'
import { createAppI18n } from '@/locales'
import router from '@/router'
import { fetchHealth } from '@/services/health'

vi.mock('@/services/health')

async function mountApp() {
  await router.push('/setup')
  const wrapper = mount(App, { global: { plugins: [createPinia(), router, createAppI18n()] } })
  await flushPromises()
  return wrapper
}

describe('initialization screen', () => {
  beforeEach(() => {
    localStorage.clear()
    window.scrollTo = () => {}
    vi.mocked(fetchHealth).mockReset().mockResolvedValue('UP')
  })

  it('shows the project name, both titles and the connection', async () => {
    const text = (await mountApp()).text()
    expect(text).toContain('PolicyGapManagement')
    expect(text).toContain('セキュリティポリシー差異分析システム')
    expect(text).toContain('Security Policy Gap Analysis System')
    expect(text).toContain('接続済み')
  })

  it('switches language in place without losing the result', async () => {
    const wrapper = await mountApp()
    expect(document.documentElement.lang).toBe('ja')

    await wrapper.get('header button').trigger('click')
    expect(document.documentElement.lang).toBe('en')
    expect(wrapper.text()).toContain('Connected')

    await wrapper.get('header button').trigger('click')
    expect(wrapper.text()).toContain('接続済み')
    expect(fetchHealth).toHaveBeenCalledTimes(1)
  })

  it('explains a failed connection and recovers on retry', async () => {
    vi.mocked(fetchHealth).mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK'))
    const wrapper = await mountApp()
    expect(wrapper.get('[role=status]').text()).toContain('バックエンドに接続できません')

    await wrapper.get('button.primary').trigger('click')
    await flushPromises()
    expect(wrapper.get('[role=status]').text()).toContain('接続済み')
  })

  it('reports an unhealthy backend', async () => {
    vi.mocked(fetchHealth).mockResolvedValue('DOWN')
    expect((await mountApp()).get('[role=status]').text()).toContain('異常あり')
  })
})
