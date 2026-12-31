// Creates the fictional agreement PDFs in src/main/resources/agreements.
// Run from the backend folder: node scripts/agreements/generate.mjs
// Needs Google Chrome or Microsoft Edge, and BIZ UDPGothic, an openly licensed font that comes with Windows.
import { execFileSync } from 'node:child_process'
import { existsSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { pathToFileURL } from 'node:url'

const BROWSERS = [
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
]
const target = resolve('src/main/resources/agreements')

// The same values as in SampleDataRegistration. AgreementDocumentsTest compares them.
const agreements = [
  {
    file: 'cnt-001-v1',
    client: 'Client A',
    project: { ref: 'PRJ-001', en: 'ERP Development', ja: 'ERPシステム開発' },
    version: 'CNT-001 v1',
    effective: [2026, 11, 1],
    usb: 'ALLOWED',
    lock: 10,
  },
  {
    file: 'cnt-002-v1',
    client: 'Client B',
    project: { ref: 'PRJ-002', en: 'Banking System', ja: '銀行システム開発' },
    version: 'CNT-002 v1',
    effective: [2026, 12, 1],
    usb: 'BLOCKED',
    lock: 5,
  },
]

const texts = {
  en: {
    title: 'Information Security Addendum',
    subtitle: 'Security requirements for project devices',
    notice:
      'FICTIONAL SAMPLE FOR DEMONSTRATION ONLY. This document is not a real contract. The client, project and terms are invented and have no legal effect.',
    labels: ['Client', 'Project', 'Agreement version', 'Effective date'],
    date: ([y, m, d]) =>
      `${d} ${new Intl.DateTimeFormat('en', { month: 'long' }).format(new Date(y, m - 1, d))} ${y}`,
    page: ['"Page " counter(page) " of " counter(pages)', 'Fictional sample'],
    sections: (a) => [
      [
        '1. Purpose',
        `This addendum sets the security requirements for laptops used on the ${a.project.en} project (${a.project.ref}) of ${a.client}.`,
      ],
      [
        '2. Scope',
        'The requirements apply to every laptop assigned to a person working on the project, from the first day of the assignment.',
      ],
      [
        '3. Verification',
        'Before the assignment starts, a security officer compares the settings of the laptop with every clause of Section 4. The laptop may be used on the project only when all five requirements are met.',
      ],
    ],
    heading: '4. Device security requirements',
    columns: ['Clause', 'Security control', 'Requirement', 'Required value'],
    clauses: (a) => [
      a.usb === 'ALLOWED'
        ? ['USB storage', 'The use of USB storage devices is permitted on the laptop.', 'Allowed']
        : ['USB storage', 'The use of USB storage devices must be blocked on the laptop.', 'Blocked'],
      [
        'Personal email uploads',
        'Uploading files to personal email services must be blocked.',
        'Blocked',
      ],
      [
        'Screen lock',
        `The screen must lock automatically after no more than ${a.lock} minutes without input.`,
        `At most ${a.lock} minutes`,
      ],
      ['Disk encryption', 'The entire internal disk must be encrypted.', 'Enabled'],
      ['Firewall', 'The firewall of the operating system must be switched on at all times.', 'Enabled'],
    ],
    after: [
      '5. Changes',
      'A change to these requirements needs a new version of this addendum. Earlier versions stay unchanged.',
    ],
  },
  ja: {
    title: '情報セキュリティ特約',
    subtitle: 'プロジェクトで使用する端末のセキュリティ要件',
    notice:
      '【デモ用の架空文書】本書は実在の契約書ではありません。記載された顧客、プロジェクトおよび条件はすべて架空のものであり、法的効力はありません。',
    labels: ['顧客名', 'プロジェクト名', '契約書バージョン', '適用開始日'],
    date: ([y, m, d]) => `${y}年${m}月${d}日`,
    page: ['counter(page) " / " counter(pages) " ページ"', 'デモ用の架空文書'],
    sections: (a) => [
      [
        '第1条（目的）',
        `本特約は、${a.client}の「${a.project.ja}」プロジェクト（${a.project.ref}）で使用する業務用端末のセキュリティ要件を定めるものです。`,
      ],
      [
        '第2条（適用範囲）',
        '本特約の要件は、本プロジェクトに従事する者に割り当てられたすべての業務用端末に、配属開始日から適用されます。',
      ],
      [
        '第3条（確認）',
        '配属開始前に、情報セキュリティ担当者が端末の設定を第4条の各項と照合します。5項目の要件をすべて満たした端末に限り、本プロジェクトで使用できます。',
      ],
    ],
    heading: '第4条（端末のセキュリティ要件）',
    columns: ['条項', 'セキュリティ項目', '要件', '要求値'],
    clauses: (a) => [
      a.usb === 'ALLOWED'
        ? ['USBストレージ', '端末でのUSBストレージの使用を許可します。', '許可']
        : ['USBストレージ', '端末でのUSBストレージの使用を禁止します。', '禁止'],
      [
        '個人用メールへのアップロード',
        '個人用メールサービスへのファイルのアップロードを禁止します。',
        '禁止',
      ],
      [
        '画面ロック',
        `無操作の状態が${a.lock}分を超える前に、画面を自動的にロックします。`,
        `${a.lock}分以下`,
      ],
      ['ディスク暗号化', '内蔵ディスク全体を暗号化します。', '有効'],
      ['ファイアウォール', 'OSのファイアウォールを常に有効にします。', '有効'],
    ],
    after: [
      '第5条（変更）',
      '本特約の要件を変更する場合は、新しいバージョンの特約を作成します。過去のバージョンは変更しません。',
    ],
  },
}

function html(agreement, language) {
  const t = texts[language]
  const values = [
    agreement.client,
    `${agreement.project[language]} (${agreement.project.ref})`,
    agreement.version,
    t.date(agreement.effective),
  ]
  const section = ([title, text]) => `<h2>${title}</h2><p>${text}</p>`
  return `<!doctype html><html lang="${language}"><meta charset="utf-8"><title>${t.title} ${agreement.version}</title><style>
@page { size: A4; margin: 20mm 20mm 22mm;
  @bottom-left { content: "${agreement.version} · ${t.page[1]}"; font: 8.5pt 'BIZ UDPGothic'; color: #506878 }
  @bottom-right { content: ${t.page[0]}; font: 8.5pt 'BIZ UDPGothic'; color: #506878 } }
* { box-sizing: border-box; print-color-adjust: exact }
body { margin: 0; color: #162f40; font: 10.5pt/1.75 'BIZ UDPGothic' }
header { border-bottom: 2pt solid #006e64; padding-bottom: 5mm }
h1 { margin: 0; font-size: 21pt; line-height: 1.3; color: #00564f }
header p { margin: 1mm 0 0; color: #506878 }
.notice { margin: 6mm 0; padding: 3.5mm 4.5mm; border: 1pt solid #c98a2b; background: #fff7e3; color: #713905; font-size: 9.5pt; line-height: 1.6 }
dl { display: grid; grid-template-columns: 45mm 1fr; margin: 0; border-top: .75pt solid #cbd8da }
dt, dd { margin: 0; padding: 2mm 3mm; border-bottom: .75pt solid #cbd8da }
dt { background: #f2f6f6; color: #40596a }
dd { font-weight: bold }
h2 { margin: 6mm 0 1mm; font-size: 12pt; color: #00564f; break-after: avoid }
.requirements { break-before: page; margin-top: 0 }
p { margin: 0 }
table { width: 100%; margin-top: 2mm; border-collapse: collapse; line-height: 1.6 }
th, td { padding: 2.6mm 3mm; border: .75pt solid #cbd8da; text-align: left; vertical-align: top }
th { background: #e1f2ef; color: #00564f; white-space: nowrap }
tr { break-inside: avoid }
td:first-child, td:last-child { font-weight: bold; white-space: nowrap }
</style>
<header><h1>${t.title}</h1><p>${t.subtitle}</p></header>
<div class="notice">${t.notice}</div>
<dl>${t.labels.map((label, i) => `<dt>${label}</dt><dd>${values[i]}</dd>`).join('')}</dl>
${t.sections(agreement).map(section).join('')}
<h2 class="requirements">${t.heading}</h2>
<table><thead><tr>${t.columns.map((c) => `<th>${c}</th>`).join('')}</tr></thead><tbody>
${t
  .clauses(agreement)
  .map((row, i) => `<tr><td>§4.${i + 1}</td>${row.map((cell) => `<td>${cell}</td>`).join('')}</tr>`)
  .join('')}
</tbody></table>
${section(t.after)}
</html>`
}

const browser = BROWSERS.find(existsSync)
if (!browser) throw new Error('Google Chrome or Microsoft Edge is required')
const work = mkdtempSync(join(tmpdir(), 'agreements-'))
try {
  for (const agreement of agreements) {
    for (const language of ['en', 'ja']) {
      const source = join(work, `${agreement.file}-${language}.html`)
      const pdf = join(target, `${agreement.file}-${language}.pdf`)
      writeFileSync(source, html(agreement, language))
      execFileSync(
        browser,
        [
          '--headless=new',
          '--disable-gpu',
          '--no-pdf-header-footer',
          `--user-data-dir=${join(work, 'profile')}`,
          `--print-to-pdf=${pdf}`,
          pathToFileURL(source).href,
        ],
        { stdio: 'ignore', timeout: 60_000 },
      )
      console.log(`${pdf} ${readFileSync(pdf).length} bytes`)
    }
  }
} finally {
  rmSync(work, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 })
}
