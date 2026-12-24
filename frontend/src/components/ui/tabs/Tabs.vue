<script setup lang="ts">
import { TabsContent, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import { cn } from '@/lib/utils'

export interface TabItem {
  value: string
  label: string
  disabled?: boolean
}

const model = defineModel<string | undefined>()
const props = defineProps<{ items: TabItem[]; class?: string }>()
</script>

<template>
  <TabsRoot v-model="model" :class="cn('flex flex-col gap-4', props.class)">
    <TabsList class="inline-flex w-full items-center gap-1 rounded-lg border border-solid border-border/80 bg-muted/70 p-1 sm:w-auto">
      <TabsTrigger
        v-for="item in props.items"
        :key="item.value"
        :value="item.value"
        :disabled="item.disabled"
        class="ui-focus inline-flex flex-1 items-center justify-center whitespace-nowrap rounded-md px-3 py-1.5 text-sm font-medium text-muted-foreground transition-colors duration-ui hover:text-foreground data-[state=active]:bg-card data-[state=active]:text-foreground data-[state=active]:shadow-sm disabled:pointer-events-none disabled:opacity-50 sm:flex-none"
      >
        {{ item.label }}
      </TabsTrigger>
    </TabsList>
    <TabsContent v-for="item in props.items" :key="item.value" :value="item.value" class="focus:outline-none">
      <slot :name="`content-${item.value}`" :item="item" />
    </TabsContent>
  </TabsRoot>
</template>
