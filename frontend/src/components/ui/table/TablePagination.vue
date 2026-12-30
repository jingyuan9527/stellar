<script setup lang="ts">
import { computed } from 'vue'
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import Button from '../button/Button.vue'
import Select from '../select/Select.vue'

const props = withDefaults(
  defineProps<{
    page: number
    pageSize: number
    total: number
    pageSizes?: number[]
    compact?: boolean
  }>(),
  { pageSizes: () => [10, 20, 50], compact: false },
)

const emit = defineEmits<{
  pageChange: [page: number]
  sizeChange: [size: number]
}>()

type PageItem = number | 'start-ellipsis' | 'end-ellipsis'

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)))
const currentPage = computed(() => Math.min(Math.max(1, props.page), totalPages.value))

const sizeOptions = computed(() =>
  props.pageSizes.map((size) => ({ label: `${size} 条/页`, value: String(size) })),
)

const sizeValue = computed({
  get: () => String(props.pageSize),
  set: (value: string | undefined) => {
    if (value) emit('sizeChange', Number(value))
  },
})

const pageItems = computed<PageItem[]>(() => {
  if (totalPages.value <= 7) {
    return Array.from({ length: totalPages.value }, (_, index) => index + 1)
  }

  let start = Math.max(2, currentPage.value - 2)
  let end = Math.min(totalPages.value - 1, currentPage.value + 2)
  if (currentPage.value <= 4) {
    start = 2
    end = 5
  } else if (currentPage.value >= totalPages.value - 3) {
    start = totalPages.value - 4
    end = totalPages.value - 1
  }

  return [
    1,
    ...(start > 2 ? (['start-ellipsis'] as const) : []),
    ...Array.from({ length: end - start + 1 }, (_, index) => start + index),
    ...(end < totalPages.value - 1 ? (['end-ellipsis'] as const) : []),
    totalPages.value,
  ]
})

function goTo(page: number) {
  if (page >= 1 && page <= totalPages.value && page !== currentPage.value) {
    emit('pageChange', page)
  }
}
</script>

<template>
  <div
    :class="compact
      ? 'flex items-center justify-between gap-2 px-2 py-2'
      : 'flex flex-col gap-3 border-t border-solid border-border px-4 py-3 sm:flex-row sm:items-center sm:justify-between'"
  >
    <div :class="compact ? 'flex shrink-0 items-center gap-1.5 text-[10px] text-muted-foreground' : 'flex flex-wrap items-center gap-3 text-xs text-muted-foreground'">
      <span class="whitespace-nowrap">共 {{ total }} 条</span>
      <Select
        v-model="sizeValue"
        :options="sizeOptions"
        :class="compact ? 'w-[88px] text-[10px]' : 'w-[112px]'"
        :placeholder="`${pageSize} 条/页`"
        trigger-label="每页条数"
      />
    </div>

    <nav class="flex shrink-0 items-center gap-1" aria-label="分页">
      <Button
        variant="outline"
        size="icon"
        :class="compact ? 'size-7 border-0' : 'size-8 border-0'"
        :disabled="currentPage <= 1"
        aria-label="上一页"
        @click="goTo(currentPage - 1)"
      >
        <ChevronLeft class="size-4" />
      </Button>

      <span
        :class="compact
          ? 'min-w-[44px] px-1 text-center text-[10px] tabular-nums text-muted-foreground'
          : 'px-2 text-xs tabular-nums text-muted-foreground sm:hidden'"
      >
        {{ currentPage }} / {{ totalPages }}
      </span>
      <div v-if="!compact" class="hidden items-center gap-1 sm:flex">
        <template v-for="item in pageItems" :key="item">
          <span v-if="typeof item === 'string'" class="px-1.5 text-muted-foreground" aria-hidden="true">&hellip;</span>
          <Button
            v-else
            :variant="item === currentPage ? 'default' : 'ghost'"
            size="icon"
            class="size-8 border-0 text-xs"
            :aria-current="item === currentPage ? 'page' : undefined"
            :aria-label="`第 ${item} 页`"
            @click="goTo(item)"
          >
            {{ item }}
          </Button>
        </template>
      </div>

      <Button
        variant="outline"
        size="icon"
        :class="compact ? 'size-7 border-0' : 'size-8 border-0'"
        :disabled="currentPage >= totalPages"
        aria-label="下一页"
        @click="goTo(currentPage + 1)"
      >
        <ChevronRight class="size-4" />
      </Button>
    </nav>
  </div>
</template>
