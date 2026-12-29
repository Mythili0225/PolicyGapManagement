import { beforeEach, describe, expect, it, vi } from 'vitest'

import { createAppI18n, storeLocale } from '..'
import en from '../en'
import ja from '../ja'

function keys(node: object, prefix = ''): string[] {
  return Object.entries(node).flatMap(([key, value]) =>
    typeof value === 'object' ? keys(value, `${prefix}${key}.`) : [`${prefix}${key}`],
  )
}

const startLocale = () => createAppI18n().global.locale.value

describe('locales', () => {
  beforeEach(() => localStorage.clear())

  it('starts in Japanese', () => {
    expect(startLocale()).toBe('ja')
  })

  it('remembers the chosen language and nothing else', () => {
    storeLocale('en')
    expect(startLocale()).toBe('en')
    expect({ ...localStorage }).toEqual({ 'policygapmanagement.language': 'en' })
    storeLocale('ja')
    expect(startLocale()).toBe('ja')
  })

  it('ignores an unknown stored language', () => {
    localStorage.setItem('policygapmanagement.language', 'fr')
    expect(startLocale()).toBe('ja')
  })

  it('works while browser storage is blocked', () => {
    const blocked = () => {
      throw new DOMException('Blocked', 'SecurityError')
    }
    const get = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(blocked)
    const set = vi.spyOn(Storage.prototype, 'setItem').mockImplementation(blocked)
    expect(() => storeLocale('en')).not.toThrow()
    expect(startLocale()).toBe('ja')
    get.mockRestore()
    set.mockRestore()
  })

  it('has the same keys in both languages', () => {
    expect(keys(en).sort()).toEqual(keys(ja).sort())
  })
})
