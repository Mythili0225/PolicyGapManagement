import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from 'axios'

import { http } from '@/services/http'
import type { ReviewList, ReviewSummary } from '@/types/review'
import type {
  AcceptedEvidence,
  Approval,
  CorrectionRequest,
  Evidence,
  Finding,
  ReviewDetail,
  Rule,
  Run,
  Setting,
} from '@/types/reviewDetail'

export const officer = {
  officerId: 7,
  role: 'SECURITY_OFFICER',
  name: { en: 'Test Officer', ja: '試験 担当' },
}

export const PASSWORD = ' made-up password '

/** Made-up reviews: one approved, one not assessed, one with gaps. */
export const REVIEWS: ReviewSummary[] = [
  {
    reviewId: 11,
    clientRef: 'Client X',
    projectRef: 'PRJ-X',
    projectName: { en: 'Project X', ja: 'プロジェクトX' },
    employeeRef: 'EMP-X',
    employeeName: { en: 'Employee X', ja: '社員X' },
    deviceRef: 'PC-X',
    status: 'APPROVED',
    passedCount: 5,
    requiredCount: 5,
    openGapCount: 0,
    revision: 3,
  },
  {
    reviewId: 12,
    clientRef: 'Client Y',
    projectRef: 'PRJ-Y',
    projectName: { en: 'Project Y', ja: 'プロジェクトY' },
    employeeRef: 'EMP-Y',
    employeeName: { en: 'Employee Y', ja: '社員Y' },
    deviceRef: 'PC-Y',
    status: 'REVIEW_REQUIREMENTS',
    passedCount: null,
    requiredCount: 5,
    openGapCount: 0,
    revision: 0,
  },
  {
    reviewId: 13,
    clientRef: 'Client Y',
    projectRef: 'PRJ-Z',
    projectName: { en: 'Project Z', ja: 'プロジェクトZ' },
    employeeRef: 'EMP-Z',
    employeeName: { en: 'Employee Z', ja: '社員Z' },
    deviceRef: 'PC-Z',
    status: 'GAPS_FOUND',
    passedCount: 2,
    requiredCount: 5,
    openGapCount: 3,
    revision: 2,
  },
]

/** The requirements of every made-up agreement. */
export const RULES: Rule[] = [
  { controlCode: 'USB', clause: '§4.1', operator: 'EQ', targetValue: 'BLOCKED', unit: null },
  { controlCode: 'MAIL', clause: '§4.2', operator: 'EQ', targetValue: 'BLOCKED', unit: null },
  { controlCode: 'LOCK', clause: '§4.3', operator: 'LTE', targetValue: '5', unit: 'min' },
  { controlCode: 'DISK', clause: '§4.4', operator: 'EQ', targetValue: 'ENABLED', unit: null },
  { controlCode: 'FIREWALL', clause: '§4.5', operator: 'EQ', targetValue: 'ENABLED', unit: null },
]

/** The first controls fail and the others pass. */
function assessment({ passedCount, requiredCount }: ReviewSummary) {
  if (passedCount === null) return { settings: [], latestRun: null, initialRun: null }
  const failed = requiredCount - passedCount
  const wrong = ['ALLOWED', 'ALLOWED', '15', 'DISABLED', 'DISABLED']
  const findings = RULES.map(({ controlCode, targetValue }, index): Finding => ({
    controlCode,
    effectiveValue: index < failed ? wrong[index]! : targetValue,
    outcome: index < failed ? 'GAP' : 'PASS',
  }))
  const settings = findings.map(({ controlCode, effectiveValue }): Setting => ({
    controlCode,
    observedValue: effectiveValue,
    source: 'IT list',
    observedAt: '2026-11-17T00:00:00Z',
    verified: true,
  }))
  const assessedAt = '2026-11-17T01:00:00Z'
  const run = { runId: 1, runNo: 1, assessedAt, passedCount, requiredCount, findings }
  return { settings, latestRun: run, initialRun: run }
}

/** The answer of A05 for one of the reviews. Only the first one has an end date. */
export function detailOf(item: ReviewSummary, rules = RULES, frozen = false) {
  const { reviewId, status, revision } = item
  const { clientRef, projectRef, projectName, employeeRef, employeeName, deviceRef } = item
  const confirmed = status !== 'REVIEW_REQUIREMENTS'
  return {
    reviewId,
    status,
    revision,
    confirmed,
    confirmedAt: confirmed ? '2026-11-16T15:30:00Z' : null,
    assignment: {
      clientRef,
      projectRef,
      projectName,
      employeeRef,
      employeeName,
      deviceRef,
      startDate: '2026-12-01',
      endDate: reviewId === 11 ? '2027-03-31' : null,
    },
    policy: {
      policyId: reviewId,
      version: `AGR-${reviewId}`,
      effectiveDate: '2026-11-01',
      frozen: frozen || confirmed,
      rules,
    },
    ...assessment(item),
    request: null,
    evidence: [],
    acceptedEvidence: [],
    approval:
      status === 'APPROVED'
        ? { runId: 1, approvedBy: officer.name, approvedAt: '2026-11-17T01:30:00Z' }
        : null,
  }
}

interface Request {
  method: string
  url: string
  params: unknown
  token: string | undefined
  ifMatch: string | undefined
  body: unknown
}

/** Follows the session and CSRF rules of the real backend, in place of the network. */
export class FakeBackend {
  signedIn = false
  token = 'token-1'
  requests: Request[] = []
  reviews = REVIEWS
  /** Set to answer the next review lists differently. */
  overrideReviews: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next requests differently, by method. */
  override: Record<string, (config: InternalAxiosRequestConfig) => Promise<never>> = {}
  /** Set to answer the next review details differently. */
  overrideDetail: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next confirmations or agreements differently. */
  overrideConfirmation: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  overrideAgreement: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next assessments differently. */
  overrideAssessment: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next correction requests or simulations differently. */
  overrideCorrection: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  overrideSimulation: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next report files, or the next marks and decisions, differently. */
  overrideFile: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  overrideDecision: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Set to answer the next approvals or generated reports differently. */
  overrideApproval: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  overrideReport: ((config: InternalAxiosRequestConfig) => Promise<unknown>) | null = null
  /** Correction requests and the reports of their latest response, by review. */
  corrections = new Map<number, { request: CorrectionRequest; evidence: Evidence[] }>()
  /** Results of assessments and drafts, by review. */
  recorded = new Map<number, Pick<ReviewDetail, 'settings' | 'latestRun'>>()
  /** First runs, accepted reports and approvals, by review. */
  initial = new Map<number, Run>()
  accepted = new Map<number, AcceptedEvidence[]>()
  approvals = new Map<number, Approval>()
  /** Reviews whose agreement another review has confirmed. */
  frozen: number[] = []
  /** Rules changed by a confirmation. */
  private rules = new Map<number, Rule[]>()
  private issued = 1

  constructor() {
    // The router scrolls after navigating, which jsdom cannot do.
    window.scrollTo = () => {}
    // jsdom has no modal dialogs and no object URLs.
    HTMLDialogElement.prototype.showModal = function () {
      this.open = true
    }
    HTMLDialogElement.prototype.close = function () {
      this.open = false
    }
    let files = 0
    URL.createObjectURL = () => `blob:test-${++files}`
    URL.revokeObjectURL = () => {}
    http.defaults.adapter = (config) => this.handle(config)
  }

  sent(method: string) {
    return this.requests.filter((request) => request.method === method)
  }

  /** What happens on the server when the session times out. */
  expireSession() {
    this.signedIn = false
    this.token = `token-${++this.issued}`
  }

  async fail(config: InternalAxiosRequestConfig, status: number, data: unknown): Promise<never> {
    throw new AxiosError(
      'Rejected',
      undefined,
      config,
      undefined,
      this.answer(config, status, data),
    )
  }

  listed() {
    return this.requests.filter((request) => request.url === '/api/v1/reviews')
  }

  /** Filters and counts like the real backend. */
  private list({ clientRef, status }: { clientRef?: string; status?: string }): ReviewList {
    const items = this.reviews.filter(
      (item) => (!clientRef || item.clientRef === clientRef) && (!status || item.status === status),
    )
    const approved = items.filter((item) => item.status === 'APPROVED')
    const devices = (list: ReviewSummary[]) => new Set(list.map((item) => item.deviceRef)).size
    return {
      counts: {
        totalDevices: devices(items),
        pendingReviews: items.length - approved.length,
        approvedDevices: devices(approved),
        openGaps: items.reduce((sum, item) => sum + item.openGapCount, 0),
      },
      items,
    }
  }

  answer(config: InternalAxiosRequestConfig, status: number, data: unknown) {
    return { status, data, statusText: '', headers: {}, config }
  }

  private error(config: InternalAxiosRequestConfig, status: number, code: string, key: string) {
    return this.fail(config, status, { code, messageKey: key, traceId: 'trace-1' })
  }

  private detail(item: ReviewSummary) {
    const { reviewId } = item
    const answer: Omit<ReviewDetail, 'approvalChecks'> = {
      ...detailOf(item, this.rules.get(reviewId), this.frozen.includes(reviewId)),
      ...this.recorded.get(reviewId),
      ...this.corrections.get(reviewId),
      acceptedEvidence: this.accepted.get(reviewId) ?? [],
    }
    answer.approval = this.approvals.get(reviewId) ?? answer.approval
    answer.initialRun = this.initial.get(reviewId) ?? answer.latestRun
    const { latestRun, request, confirmed } = answer
    const gaps = answer.initialRun?.findings.filter((finding) => finding.outcome === 'GAP') ?? []
    const passed = latestRun?.passedCount === 5
    const approvalChecks: ReviewDetail['approvalChecks'] = [
      { code: 'REQUIREMENTS_CONFIRMED', passed: confirmed },
      { code: 'CONTROLS_PASSED', passed },
      { code: 'CORRECTIONS_CLOSED', passed: !!latestRun && request?.status !== 'OPEN' },
      {
        code: 'EVIDENCE_REVIEWED',
        passed: passed && gaps.length <= answer.acceptedEvidence.length,
      },
    ]
    return { ...answer, approvalChecks }
  }

  /** Approves like the real backend, as far as the screen depends on it. */
  private async approve(
    config: InternalAxiosRequestConfig,
    review: ReviewSummary,
    body: { runId: number; confirmed: boolean },
    token: string | undefined,
    ifMatch: string | undefined,
  ) {
    if (token !== this.token) return this.error(config, 403, 'DENIED', 'M02')
    if (this.overrideApproval) return (await this.overrideApproval(config)) as never
    if (ifMatch !== `"${review.revision}"`) return this.error(config, 409, 'STALE', 'M09')
    const { latestRun, approvalChecks } = this.detail(review)
    if (
      review.status !== 'READY_FOR_APPROVAL' ||
      !body.confirmed ||
      body.runId !== latestRun?.runId ||
      approvalChecks.some((check) => !check.passed)
    )
      return this.error(config, 409, 'STATE', 'M08')
    const { name } = officer
    const approval = { runId: body.runId, approvedBy: name, approvedAt: '2026-12-30T05:00:00Z' }
    this.approvals.set(review.reviewId, approval)
    return this.answer(config, 201, { ...this.save(review, 'APPROVED'), ...approval })
  }

  private async report(config: InternalAxiosRequestConfig, review: ReviewSummary) {
    if (this.overrideReport) return (await this.overrideReport(config)) as never
    if (review.status !== 'APPROVED') return this.error(config, 409, 'STATE', 'M08')
    const type = config.params.format === 'csv' ? 'text/csv' : 'text/html'
    return this.answer(config, 200, new Blob(['report'], { type: `${type};charset=utf-8` }))
  }

  private save(review: ReviewSummary, status: ReviewSummary['status']) {
    const saved = { ...review, status, revision: review.revision + 1 }
    this.reviews = this.reviews.map((entry) => (entry === review ? saved : entry))
    return { reviewId: saved.reviewId, status, revision: saved.revision }
  }

  /** Finds the gaps itself, like the real backend. Its input checks are left to its own tests. */
  private async correct(
    config: InternalAxiosRequestConfig,
    review: ReviewSummary,
    body: { runId: number; ownerTeam: string; dueDate: string; instructions: string },
    token: string | undefined,
    ifMatch: string | undefined,
  ) {
    if (token !== this.token) return this.error(config, 403, 'DENIED', 'M02')
    if (this.overrideCorrection) return (await this.overrideCorrection(config)) as never
    if (ifMatch !== `"${review.revision}"`) return this.error(config, 409, 'STALE', 'M09')
    const { policy, latestRun } = this.detail(review)
    const items = latestRun!.findings
      .filter((finding) => finding.outcome === 'GAP')
      .map(({ controlCode, effectiveValue }, index) => ({
        itemId: index + 1,
        controlCode,
        previousValue: effectiveValue,
        requestedValue: policy.rules.find((rule) => rule.controlCode === controlCode)!.targetValue,
      }))
    const request: CorrectionRequest = {
      correctionId: 80,
      ...body,
      status: 'OPEN',
      items,
      history: [],
      scenarios: items.some((item) => item.controlCode === 'LOCK')
        ? ['ALL_FIXED', 'LOCK_6', 'WRONG_DEVICE']
        : ['ALL_FIXED', 'WRONG_DEVICE'],
    }
    this.corrections.set(review.reviewId, { request, evidence: [] })
    return this.answer(config, 201, {
      ...this.save(review, 'IN_PROGRESS'),
      correctionId: 80,
      request,
    })
  }

  private async simulate(
    config: InternalAxiosRequestConfig,
    correctionId: number,
    scenario: string,
    token: string | undefined,
    ifMatch: string | undefined,
  ) {
    if (token !== this.token) return this.error(config, 403, 'DENIED', 'M02')
    if (this.overrideSimulation) return (await this.overrideSimulation(config)) as never
    const [reviewId, { request }] = [...this.corrections].find(
      ([, entry]) => entry.request.correctionId === correctionId,
    )!
    const review = this.reviews.find((entry) => entry.reviewId === reviewId)!
    if (ifMatch !== `"${review.revision}"`) return this.error(config, 409, 'STALE', 'M09')
    const version = request.history.length + 1
    const evidence = request.items.map(({ controlCode, requestedValue }, index): Evidence => ({
      evidenceId: 200 + version * 10 + index,
      controlCode,
      deviceRef: scenario === 'WRONG_DEVICE' && !index ? 'PC-999' : review.deviceRef,
      tester: 'Test IT (simulated)',
      testedAt: '2026-12-30T03:00:00Z',
      procedure: 'Tried it',
      result: 'It worked',
      openedAt: null,
      reviewedAt: null,
      observedValue:
        scenario === 'LOCK_6' && controlCode === 'LOCK'
          ? String(Number(requestedValue) + 1)
          : requestedValue,
    }))
    const response = {
      responseId: 90 + version,
      version,
      submittedAt: '2026-12-30T03:00:00Z',
      decision: 'PENDING' as const,
      returnReason: null,
    }
    const answered = { ...request, history: [response, ...request.history], scenarios: [] }
    this.corrections.set(reviewId, { request: answered, evidence })
    return this.answer(config, 201, {
      ...this.save(review, 'REVIEW_EVIDENCE'),
      responseId: response.responseId,
      version,
      evidenceIds: evidence.map((report) => report.evidenceId),
      request: answered,
      evidence,
    })
  }

  /** Marks, returns or accepts evidence. Checks what the screen depends on. */
  private async decide(
    config: InternalAxiosRequestConfig,
    action: 'review' | 'return' | 'accept',
    id: number,
    body: { action?: string; reason?: string } | undefined,
    token: string | undefined,
    ifMatch: string | undefined,
  ) {
    if (token !== this.token) return this.error(config, 403, 'DENIED', 'M02')
    if (this.overrideDecision) return (await this.overrideDecision(config)) as never
    const [reviewId, { request, evidence }] = [...this.corrections].find(([, entry]) =>
      action === 'review'
        ? entry.evidence.some((report) => report.evidenceId === id)
        : entry.request.history[0]?.responseId === id,
    )!
    const review = this.reviews.find((entry) => entry.reviewId === reviewId)!
    if (ifMatch !== `"${review.revision}"`) return this.error(config, 409, 'STALE', 'M09')
    if (review.status !== 'REVIEW_EVIDENCE') return this.error(config, 409, 'STATE', 'M08')
    const now = '2026-12-30T04:00:00Z'
    if (action === 'review') {
      const report = evidence.find((entry) => entry.evidenceId === id)!
      if (body!.action === 'REVIEW' && !report.openedAt)
        return this.error(config, 409, 'EVIDENCE', 'M07')
      const mark =
        body!.action === 'OPEN'
          ? { openedAt: now, reviewedAt: null }
          : { openedAt: report.openedAt, reviewedAt: now }
      const marked = evidence.map((entry) => (entry === report ? { ...entry, ...mark } : entry))
      this.corrections.set(reviewId, { request, evidence: marked })
      return this.answer(config, 200, {
        ...this.save(review, review.status),
        evidenceId: id,
        ...mark,
      })
    }
    const [latest, ...earlier] = request.history
    if (action === 'return') {
      const returned: CorrectionRequest = {
        ...request,
        history: [{ ...latest!, decision: 'RETURNED', returnReason: body!.reason! }, ...earlier],
        scenarios: ['ALL_FIXED'],
      }
      this.corrections.set(reviewId, { request: returned, evidence })
      return this.answer(config, 200, { ...this.save(review, 'IN_PROGRESS'), request: returned })
    }
    if (evidence.some((report) => !report.reviewedAt || report.deviceRef !== review.deviceRef))
      return this.error(config, 409, 'EVIDENCE', 'M07')
    const { latestRun, settings, policy } = this.detail(review)
    const findings = latestRun!.findings.map((finding): Finding => {
      const report = evidence.find((entry) => entry.controlCode === finding.controlCode)
      if (!report) return finding
      const rule = policy.rules.find((entry) => entry.controlCode === finding.controlCode)!
      const pass =
        rule.operator === 'LTE'
          ? Number(report.observedValue) <= Number(rule.targetValue)
          : report.observedValue === rule.targetValue
      return {
        controlCode: finding.controlCode,
        effectiveValue: report.observedValue,
        outcome: pass ? 'PASS' : 'GAP',
      }
    })
    const passedCount = findings.filter((finding) => finding.outcome === 'PASS').length
    const run = { ...latestRun!, runId: 72, runNo: latestRun!.runNo + 1, passedCount, findings }
    const closed: CorrectionRequest = {
      ...request,
      status: 'CLOSED',
      history: [{ ...latest!, decision: 'ACCEPTED' }, ...earlier],
    }
    this.corrections.set(reviewId, { request: closed, evidence })
    this.recorded.set(reviewId, { settings, latestRun: run })
    if (!this.initial.has(reviewId)) this.initial.set(reviewId, latestRun!)
    this.accepted.set(reviewId, [
      ...(this.accepted.get(reviewId) ?? []),
      ...evidence.map((report) => ({
        correctionId: request.correctionId,
        version: latest!.version,
        previousValue: request.items.find((item) => item.controlCode === report.controlCode)!
          .previousValue,
        report,
      })),
    ])
    this.reviews = this.reviews.map((entry) =>
      entry === review ? { ...entry, passedCount, openGapCount: 5 - passedCount } : entry,
    )
    const saved = this.save(
      this.reviews.find((entry) => entry.reviewId === reviewId)!,
      passedCount === 5 ? 'READY_FOR_APPROVAL' : 'GAPS_FOUND',
    )
    return this.answer(config, 201, {
      ...saved,
      runId: run.runId,
      passedCount,
      latestRun: run,
      request: closed,
    })
  }

  /** Compares like the real backend. Its input checks are left to its own tests. */
  private async assess(
    config: InternalAxiosRequestConfig,
    review: ReviewSummary,
    body: { source: string; observedAt: string; values: Record<string, string | number | null> },
    token: string | undefined,
    ifMatch: string | undefined,
  ) {
    if (token !== this.token) return this.error(config, 403, 'DENIED', 'M02')
    if (this.overrideAssessment) return (await this.overrideAssessment(config)) as never
    if (ifMatch !== `"${review.revision}"`) return this.error(config, 409, 'STALE', 'M09')
    const { source, observedAt, values } = body
    const settings = RULES.map(({ controlCode }): Setting => {
      const observedValue = values[controlCode]?.toString() ?? null
      const verified = !!(source && observedAt && observedValue && observedValue !== '0')
      const time = observedAt && new Date(observedAt).toISOString()
      return { controlCode, observedValue, source, observedAt: time, verified }
    })
    const complete = settings.every((setting) => setting.verified)
    const findings = RULES.map(({ controlCode, operator, targetValue }): Finding => {
      const value = String(values[controlCode])
      const pass = operator === 'LTE' ? Number(value) <= Number(targetValue) : value === targetValue
      return { controlCode, effectiveValue: value, outcome: pass ? 'PASS' : 'GAP' }
    })
    const passedCount = findings.filter((finding) => finding.outcome === 'PASS').length
    const run = {
      runId: 50,
      runNo: 1,
      assessedAt: '2026-12-30T00:00:00Z',
      passedCount,
      requiredCount: 5,
      findings,
    }
    const passed = passedCount === 5 ? ('READY_FOR_APPROVAL' as const) : ('GAPS_FOUND' as const)
    const saved = {
      ...review,
      status: complete ? passed : ('EVIDENCE_NEEDED' as const),
      revision: review.revision + 1,
      passedCount: complete ? passedCount : null,
      openGapCount: complete ? 5 - passedCount : 0,
    }
    this.reviews = this.reviews.map((entry) => (entry === review ? saved : entry))
    this.recorded.set(review.reviewId, { settings, latestRun: complete ? run : null })
    const { reviewId, status, revision } = saved
    return complete
      ? this.answer(config, 201, { reviewId, status, revision, ...run, settings })
      : this.answer(config, 200, {
          code: 'INCOMPLETE',
          messageKey: 'M05',
          reviewId,
          status,
          revision,
          fields: settings.filter((entry) => !entry.verified).map((entry) => entry.controlCode),
          settings,
        })
  }

  /** Follows the order of the checks in the real backend. Its rule checks are left to its own tests. */
  private async confirm(
    config: InternalAxiosRequestConfig,
    review: ReviewSummary,
    body: { rules: Rule[] },
    token: string | undefined,
    ifMatch: string | undefined,
  ) {
    if (token !== this.token) return this.error(config, 403, 'DENIED', 'M02')
    if (this.overrideConfirmation) return (await this.overrideConfirmation(config)) as never
    if (ifMatch !== `"${review.revision}"`) return this.error(config, 409, 'STALE', 'M09')
    const saved = {
      ...review,
      status: 'READY_TO_ASSESS' as const,
      revision: review.revision + 1,
    }
    this.reviews = this.reviews.map((entry) => (entry === review ? saved : entry))
    this.rules.set(
      review.reviewId,
      RULES.map((rule, index) => ({ ...rule, targetValue: body.rules[index]!.targetValue })),
    )
    const { reviewId, status, revision, confirmedAt, policy } = this.detail(saved)
    return this.answer(config, 200, { reviewId, status, revision, confirmedAt, policy })
  }

  private async handle(config: InternalAxiosRequestConfig) {
    const method = config.method!
    const token = AxiosHeaders.from(config.headers).get('X-CSRF-TOKEN')?.toString()
    const body = config.data ? JSON.parse(config.data) : undefined
    const ifMatch = AxiosHeaders.from(config.headers).get('If-Match')?.toString()
    this.requests.push({ method, url: config.url!, params: config.params, token, ifMatch, body })

    if (this.override[method]) return this.override[method](config)
    if (config.url !== '/api/v1/session') {
      if (!this.signedIn) return this.error(config, 401, 'AUTH', 'M01')
      const [, target, part] =
        config.url!.match(
          /^\/api\/v1\/reviews\/(\d+)\/(policy|agreement|runs|corrections|approval|report)$/,
        ) ?? []
      const review = this.reviews.find((entry) => entry.reviewId === Number(target))
      if (review && part === 'policy') return this.confirm(config, review, body, token, ifMatch)
      if (review && part === 'runs') return this.assess(config, review, body, token, ifMatch)
      if (review && part === 'approval') return this.approve(config, review, body, token, ifMatch)
      if (review && part === 'report') return this.report(config, review)
      if (review && part === 'corrections')
        return this.correct(config, review, body, token, ifMatch)
      const correction = config.url!.match(/^\/api\/v1\/corrections\/(\d+)\/simulate$/)?.[1]
      if (correction)
        return this.simulate(config, Number(correction), body.scenario, token, ifMatch)
      const [, reportId, marking] =
        config.url!.match(/^\/api\/v1\/evidence\/(\d+)(\/review)?$/) ?? []
      if (reportId && marking)
        return this.decide(config, 'review', Number(reportId), body, token, ifMatch)
      if (reportId) {
        if (this.overrideFile) return (await this.overrideFile(config)) as never
        return this.answer(config, 200, new Blob(['%PDF'], { type: 'application/pdf' }))
      }
      const [, responseId, decision] =
        config.url!.match(/^\/api\/v1\/responses\/(\d+)\/(return|accept)$/) ?? []
      if (responseId)
        return this.decide(
          config,
          decision as 'return' | 'accept',
          Number(responseId),
          body,
          token,
          ifMatch,
        )
      if (review && part === 'agreement') {
        if (this.overrideAgreement) return (await this.overrideAgreement(config)) as never
        return this.answer(config, 200, new Blob(['%PDF'], { type: 'application/pdf' }))
      }
      const id = config.url!.match(/^\/api\/v1\/reviews\/(\d+)$/)?.[1]
      if (id) {
        if (this.overrideDetail) return (await this.overrideDetail(config)) as never
        const item = this.reviews.find((review) => review.reviewId === Number(id))
        if (item) return this.answer(config, 200, this.detail(item))
      }
      if (config.url !== '/api/v1/reviews') return this.error(config, 404, 'MISSING', 'M03')
      if (this.overrideReviews) return (await this.overrideReviews(config)) as never
      return this.answer(config, 200, this.list(config.params ?? {}))
    }
    if (method === 'get') {
      const session = { signedIn: this.signedIn, csrfToken: this.token }
      return this.answer(config, 200, this.signedIn ? { ...session, officer } : session)
    }
    if (token !== this.token) {
      return this.signedIn || method === 'post'
        ? this.error(config, 403, 'DENIED', 'M02')
        : this.error(config, 401, 'AUTH', 'M01')
    }
    if (method === 'post') {
      if (body.loginName !== 'test_officer' || body.password !== PASSWORD) {
        return this.error(config, 401, 'AUTH', 'M01')
      }
      this.expireSession()
      this.signedIn = true
      return this.answer(config, 200, { officer, csrfToken: this.token })
    }
    this.expireSession()
    return this.answer(config, 204, '')
  }
}
