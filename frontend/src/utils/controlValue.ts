import { useI18n } from 'vue-i18n'

import type { ControlCode, Rule } from '@/types/reviewDetail'

import { TARGETS } from './controls'

/** Setting values and requirements in the words of the current language. */
export function useControlValue() {
  const { t } = useI18n()

  const show = (code: ControlCode, value: string) =>
    TARGETS[code] ? t(`target.${value}`) : t('requirements.minutes', { minutes: value })

  const required = ({ controlCode, operator, targetValue }: Rule) =>
    operator === 'LTE' ? `≤ ${show(controlCode, targetValue)}` : show(controlCode, targetValue)

  return { show, required }
}
