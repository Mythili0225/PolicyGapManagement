const jst = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  dateStyle: 'medium',
  timeStyle: 'medium',
})

/** The design shows every time in Japan Standard Time, whatever the browser's time zone. */
export function formatJst(date: Date): string {
  return `${jst.format(date)} JST`
}

const JST_OFFSET = 9 * 60 * 60 * 1000

/** An instant as the value of a date and time field, which has no time zone of its own. */
export function toJstInput(instant: string): string {
  return new Date(Date.parse(instant) + JST_OFFSET).toISOString().slice(0, 16)
}

/** What the officer entered in Japan Standard Time, with its offset. */
export function fromJstInput(value: string): string {
  return `${value}:00+09:00`
}

/** The current date in Japan, as the value of a date field. */
export function todayInJapan(): string {
  return toJstInput(new Date().toISOString()).slice(0, 10)
}

/** A calendar date such as 2027-01-12. It has no time zone, so it is never converted. */
export function formatDate(date: string): string {
  return date.replaceAll('-', '/')
}
