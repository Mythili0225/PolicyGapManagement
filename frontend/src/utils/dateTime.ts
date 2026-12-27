const jst = new Intl.DateTimeFormat('ja-JP', {
  timeZone: 'Asia/Tokyo',
  dateStyle: 'medium',
  timeStyle: 'medium',
})

/** The design shows every time in Japan Standard Time, whatever the browser's time zone. */
export function formatJst(date: Date): string {
  return `${jst.format(date)} JST`
}
