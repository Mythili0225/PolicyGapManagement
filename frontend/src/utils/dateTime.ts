const jst = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  dateStyle: 'medium',
  timeStyle: 'medium',
})

/** The design shows every time in Japan Standard Time, whatever the browser's time zone. */
export function formatJst(date: Date): string {
  return `${jst.format(date)} JST`
}

/** A calendar date such as 2027-01-12. It has no time zone, so it is never converted. */
export function formatDate(date: string): string {
  return date.replaceAll('-', '/')
}
