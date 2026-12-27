import { createI18n } from 'vue-i18n'

import en from './en'
import ja from './ja'

export type AppLocale = 'ja' | 'en'

export function createAppI18n() {
  return createI18n<[typeof ja], AppLocale, false>({
    legacy: false,
    locale: 'ja',
    fallbackLocale: 'en',
    messages: { ja, en },
  })
}
