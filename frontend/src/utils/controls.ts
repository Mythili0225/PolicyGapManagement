import type { ControlCode } from '@/types/reviewDetail'

/** Values an agreement can require, like ControlCode in the backend. A screen lock is a number of minutes. */
export const TARGETS: Record<ControlCode, readonly string[] | null> = {
  USB: ['ALLOWED', 'BLOCKED'],
  MAIL: ['ALLOWED', 'BLOCKED'],
  LOCK: null,
  DISK: ['ENABLED', 'DISABLED'],
  FIREWALL: ['ENABLED', 'DISABLED'],
}

export const MAX_LOCK_MINUTES = 60

/** Required value of each control while the officer edits it. A number field yields a number or ''. */
export type Draft = Record<ControlCode, string | number>

export function isValidTarget(control: ControlCode, value: string | number): boolean {
  const minutes = Number(value)
  return (
    TARGETS[control]?.includes(String(value)) ??
    (value !== '' && Number.isInteger(minutes) && minutes >= 1 && minutes <= MAX_LOCK_MINUTES)
  )
}
