import { describe, expect, it } from 'vitest'

import { createAppI18n } from '..'
import en from '../en'
import ja from '../ja'

function keys(node: object, prefix = ''): string[] {
  return Object.entries(node).flatMap(([key, value]) =>
    typeof value === 'object' ? keys(value, `${prefix}${key}.`) : [`${prefix}${key}`],
  )
}

describe('locales', () => {
  it('starts in Japanese', () => {
    expect(createAppI18n().global.locale.value).toBe('ja')
  })

  it('has the same keys in both languages', () => {
    expect(keys(en).sort()).toEqual(keys(ja).sort())
  })
})
