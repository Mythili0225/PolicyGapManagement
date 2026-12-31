<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

import DataTable from '@/components/DataTable.vue'
import DetailList from '@/components/DetailList.vue'
import type { CorrectionRequest, ItResponse } from '@/types/reviewDetail'
import { useControlValue } from '@/utils/controlValue'
import { formatDate, formatJst, todayInJapan } from '@/utils/dateTime'

/** A registered correction request with every IT response to it. */
const props = defineProps<{ request: CorrectionRequest; previous: boolean }>()

const { t } = useI18n()
const { show } = useControlValue()

const TONES: Record<ItResponse['decision'], string> = {
  PENDING: 'info',
  ACCEPTED: 'ok',
  RETURNED: 'bad',
}

const rows = computed(() => {
  const { correctionId, ownerTeam, dueDate, status, items } = props.request
  const open = status === 'OPEN'
  const late = open && dueDate < todayInJapan()
  return [
    { label: t('gaps.number'), value: `CA-${correctionId}` },
    { label: t('gaps.requestStatus'), value: t(open ? 'gaps.open' : 'gaps.closed') },
    { label: t('gaps.owner'), value: ownerTeam === 'IT' ? t('gaps.ownerIT') : ownerTeam },
    {
      label: t('gaps.dueDate'),
      value: formatDate(dueDate) + (late ? ` (${t('gaps.overdue')})` : ''),
    },
    {
      label: t('gaps.items'),
      value: items
        .map(
          (item) =>
            `${t(`control.${item.controlCode}`)}: ${show(item.controlCode, item.requestedValue)}`,
        )
        .join(t('requirements.separator')),
    },
  ]
})
</script>

<template>
  <section class="panel request">
    <DetailList :title="t(previous ? 'gaps.previousRequest' : 'gaps.request')" :rows="rows" />
    <h3>{{ t('gaps.instructions') }}</h3>
    <p class="instructions">{{ request.instructions }}</p>
    <h3>{{ t('gaps.history') }}</h3>
    <p v-if="!request.history.length">{{ t('gaps.noResponse') }}</p>
    <DataTable
      v-else
      class="history"
      :label="t('gaps.history')"
      :columns="[
        t('gaps.version'),
        t('gaps.submittedAt'),
        t('gaps.decision'),
        t('gaps.returnReason'),
      ]"
    >
      <tr v-for="response in request.history" :key="response.responseId">
        <th scope="row">{{ response.version }}</th>
        <td>{{ formatJst(new Date(response.submittedAt)) }}</td>
        <td>
          <span class="pill" :class="TONES[response.decision]">
            {{ t(`gaps.${response.decision}`) }}
          </span>
        </td>
        <td class="reason">{{ response.returnReason ?? '—' }}</td>
      </tr>
    </DataTable>
  </section>
</template>

<style scoped>
.request {
  margin-top: 18px;
}

h3 {
  margin-top: 14px;
  color: #075c55;
}

.instructions {
  color: inherit;
  white-space: pre-wrap;
}

.instructions,
.reason {
  overflow-wrap: anywhere;
}

.history {
  margin-top: 8px;
}
</style>
