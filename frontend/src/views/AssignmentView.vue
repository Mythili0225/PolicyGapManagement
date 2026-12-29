<script setup lang="ts">
import { computed, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

import DetailList from '@/components/DetailList.vue'
import FailureMessage from '@/components/FailureMessage.vue'
import ScreenButton from '@/components/ScreenButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import WorkflowSteps from '@/components/WorkflowSteps.vue'
import { useReviewDetailStore } from '@/stores/reviewDetail'
import { useSessionStore } from '@/stores/session'
import { formatDate, formatJst } from '@/utils/dateTime'
import { localize } from '@/utils/localize'

/** S03. Shows who and what is under review. Nothing can be changed here. */
const props = defineProps<{ reviewId: string }>()

const { t, locale } = useI18n()
const router = useRouter()
const session = useSessionStore()
const detail = useReviewDetailStore()

watch(() => props.reviewId, detail.load, { immediate: true })

const groups = computed(() => {
  if (!detail.review) return null
  const { assignment, policy, confirmed, confirmedAt } = detail.review
  const row = (key: string, value: string) => ({ label: t(`assignment.${key}`), value })
  return {
    client: [row('client', assignment.clientRef)],
    project: [
      row('projectId', assignment.projectRef),
      row('projectName', localize(assignment.projectName, locale.value)),
      row('startDate', formatDate(assignment.startDate)),
      row('endDate', assignment.endDate ? formatDate(assignment.endDate) : t('assignment.notSet')),
    ],
    employee: [
      row('employeeId', assignment.employeeRef),
      row('employeeName', localize(assignment.employeeName, locale.value)),
    ],
    device: [row('deviceId', assignment.deviceRef)],
    agreement: [
      row('version', policy.version),
      row('effectiveDate', formatDate(policy.effectiveDate)),
      row('controls', String(policy.rules.length)),
      row('confirmation', t(confirmed ? 'assignment.confirmed' : 'assignment.unconfirmed')),
      ...(confirmedAt ? [row('confirmedAt', formatJst(new Date(confirmedAt)))] : []),
    ],
  }
})
</script>

<template>
  <h1>{{ t('menu.projects') }}</h1>
  <FailureMessage v-if="session.failure" :failure="session.failure" />
  <FailureMessage v-if="detail.failure" :failure="detail.failure" />

  <p v-if="detail.loading" class="loading" role="status">
    <span class="spinner" aria-hidden="true"></span>
    {{ t('loading') }}
  </p>

  <template v-if="detail.review && groups">
    <WorkflowSteps :status="detail.review.status" />

    <section class="summary" :aria-label="t('assignment.summary')">
      <dl>
        <div>
          <dt>{{ t('assignment.client') }}</dt>
          <dd>{{ detail.review.assignment.clientRef }}</dd>
        </div>
        <div>
          <dt>{{ t('assignment.project') }}</dt>
          <dd>{{ localize(detail.review.assignment.projectName, locale) }}</dd>
        </div>
        <div>
          <dt>{{ t('dashboard.employee') }}</dt>
          <dd>{{ localize(detail.review.assignment.employeeName, locale) }}</dd>
        </div>
        <div>
          <dt>{{ t('dashboard.device') }}</dt>
          <dd>{{ detail.review.assignment.deviceRef }}</dd>
        </div>
        <div>
          <dt>{{ t('dashboard.passed') }}</dt>
          <dd v-if="detail.review.latestRun">
            {{ detail.review.latestRun.passedCount }}/{{ detail.review.latestRun.requiredCount }}
          </dd>
          <dd v-else>
            <span aria-hidden="true">—</span>
            <span class="sr-only">{{ t('dashboard.notAssessed') }}</span>
          </dd>
        </div>
        <div>
          <dt>{{ t('dashboard.status') }}</dt>
          <dd><StatusBadge :status="detail.review.status" /></dd>
        </div>
      </dl>
    </section>

    <div class="notice" role="note">
      {{ t(detail.review.status === 'APPROVED' ? 'assignment.readOnly' : 'assignment.guidance') }}
    </div>

    <div class="cards">
      <section>
        <DetailList :title="t('assignment.clientInformation')" :rows="groups.client" />
        <DetailList :title="t('assignment.projectInformation')" :rows="groups.project" />
      </section>
      <section>
        <DetailList :title="t('assignment.employeeInformation')" :rows="groups.employee" />
        <DetailList :title="t('assignment.deviceInformation')" :rows="groups.device" />
      </section>
      <section>
        <DetailList :title="t('assignment.agreementInformation')" :rows="groups.agreement" />
      </section>
    </div>
  </template>

  <div class="buttons">
    <button type="button" @click="router.push({ name: 'home' })">{{ t('assignment.back') }}</button>
    <button
      v-if="detail.failure && detail.failure.key !== 'M03'"
      type="button"
      class="primary"
      @click="detail.load(reviewId)"
    >
      {{ t('dashboard.retry') }}
    </button>
    <ScreenButton v-if="detail.review" screen="requirements" :review-id="detail.review.reviewId">
      {{ t('assignment.next') }}
    </ScreenButton>
  </div>
</template>

<style scoped>
.loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 15vh;
}

section {
  padding: 21px 23px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: var(--surface);
}

.summary {
  margin-top: 18px;
}

.summary dl {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin: 0;
}

.summary dl > div {
  flex: 1;
  min-width: 130px;
}

.summary dt {
  margin-bottom: 4px;
  color: var(--muted);
  font-size: 12px;
}

.summary dd {
  margin: 0;
  font-weight: bold;
  overflow-wrap: anywhere;
}

.notice {
  margin: 18px 0;
  padding: 14px 17px;
  border-left: 4px solid var(--green);
  border-radius: 5px;
  background: #e1f2ee;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(300px, 100%), 1fr));
  gap: 15px;
}

.group + .group {
  margin-top: 22px;
}

.buttons {
  display: flex;
  align-items: flex-start;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 20px;
}

/* As tall as the primary button next to it. */
.buttons > button {
  padding: 12px 20px;
}

@media (max-width: 760px) {
  section {
    padding: 15px;
  }

  .summary dl > div {
    min-width: 40%;
  }

  .buttons > button {
    flex: 1 0 100%;
  }
}
</style>
