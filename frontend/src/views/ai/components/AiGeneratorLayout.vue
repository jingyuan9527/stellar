<script setup lang="ts">
import { computed } from 'vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import { useIsMobile } from '@/composables/useBreakpoint'

const props = withDefaults(defineProps<{
  asideTitle?: string
  historyTitle?: string
  drawerTitle?: string
  drawerOpen?: boolean
  drawerWidth?: number
}>(), {
  asideTitle: '生成配置',
  historyTitle: '生成历史',
  drawerTitle: '历史详情',
  drawerOpen: false,
  drawerWidth: 560,
})

const emit = defineEmits<{ 'update:drawerOpen': [boolean] }>()

const isMobile = useIsMobile()
const resolvedWidth = computed(() => (isMobile.value ? '100%' : `${props.drawerWidth}px`))
const drawerVisible = computed({
  get: () => props.drawerOpen,
  set: (value: boolean | undefined) => {
    if (value !== undefined) emit('update:drawerOpen', value)
  },
})
</script>

<template>
  <div class="grid min-w-0 items-start gap-5 lg:grid-cols-[21.5rem_minmax(0,1fr)] xl:grid-cols-[23rem_minmax(0,1fr)]">
    <aside class="min-w-0 lg:sticky lg:top-2 lg:max-h-[calc(100vh-2rem)] lg:overflow-y-auto lg:overscroll-contain">
      <section class="overflow-hidden rounded-lg border border-solid border-border/90 bg-card text-card-foreground shadow-ui">
        <header class="border-b border-solid border-border/80 px-5 py-4">
          <h2 class="m-0 text-base font-semibold tracking-normal text-foreground">{{ asideTitle }}</h2>
        </header>
        <div class="p-5">
          <slot name="aside" />
        </div>
      </section>
    </aside>

    <main class="min-w-0">
      <section v-if="$slots.history" class="overflow-hidden rounded-lg border border-solid border-border/90 bg-card text-card-foreground shadow-ui">
        <header class="flex flex-wrap items-center justify-between gap-3 border-b border-solid border-border/80 px-5 py-4">
          <h2 class="m-0 text-base font-semibold tracking-normal text-foreground">{{ historyTitle }}</h2>
          <slot v-if="$slots['history-extra']" name="history-extra" />
        </header>
        <slot name="history" />
      </section>
    </main>

    <Drawer
      v-model:open="drawerVisible"
      :title="drawerTitle"
      :style="{ width: resolvedWidth }"
    >
      <slot name="drawer" />
    </Drawer>
  </div>
</template>
