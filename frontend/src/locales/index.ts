import { createI18n } from 'vue-i18n'

import en from './en'
import ja from './ja'

export type AppLocale = 'ja' | 'en'

const STORAGE_KEY = 'policygapmanagement.language'

/** The language chosen earlier on this computer, or Japanese. */
function storedLocale(): AppLocale {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'en' ? 'en' : 'ja'
  } catch {
    return 'ja' // Storage can be blocked.
  }
}

/** The language is the only thing this application keeps in the browser. */
export function storeLocale(locale: AppLocale) {
  try {
    localStorage.setItem(STORAGE_KEY, locale)
  } catch {
    // The choice then lasts until the page is reloaded.
  }
}

export function createAppI18n() {
  return createI18n<[typeof ja], AppLocale, false>({
    legacy: false,
    locale: storedLocale(),
    fallbackLocale: 'en',
    messages: { ja, en },
  })
}
