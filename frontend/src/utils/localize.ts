import type { LocalizedName } from '@/types/session'

export function localize(name: LocalizedName, locale: string): string {
  return locale === 'ja' ? name.ja : name.en
}
