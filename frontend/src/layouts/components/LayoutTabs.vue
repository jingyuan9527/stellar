<script setup lang="ts">
import { useRouter } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import DropdownMenu from '@/components/ui/dropdown-menu/DropdownMenu.vue'
import { useTabStore } from '@/store/tab'
import { iconMap } from '@/utils/icons'

const router = useRouter()
const tabStore = useTabStore()
const emit = defineEmits<{ refresh: [] }>()

function navigate(path: string) {
  if (path !== tabStore.activePath) {
    router.push(path)
  }
}

function closeTab(path: string) {
  tabStore.removeTab(path)
}

const actionOptions = [
  { label: '刷新当前', value: 'refresh' },
  { separator: true, label: '' },
  { label: '关闭其他', value: 'others' },
  { label: '关闭全部', value: 'all' },
]

function handleAction(item: { value?: string }) {
  if (item.value === 'refresh') {
    emit('refresh')
  } else if (item.value === 'others') {
    tabStore.removeOthers(tabStore.activePath)
  } else if (item.value === 'all') {
    tabStore.removeAll()
  }
}
</script>

<template>
  <div class="flex h-10 shrink-0 items-center border-b border-solid border-border bg-background/95 px-2">
    <div class="flex min-w-0 flex-1 items-center gap-1 overflow-x-auto py-1 [scrollbar-width:none] [&::-webkit-scrollbar]:hidden">
      <div
        v-for="tab in tabStore.tabs"
        :key="tab.path"
        class="flex h-7 shrink-0 items-center rounded-md border border-solid transition-colors duration-ui"
        :class="tab.path === tabStore.activePath
          ? 'border-primary/20 bg-accent text-accent-foreground'
          : 'border-transparent text-muted-foreground hover:bg-muted hover:text-foreground'"
      >
        <button
          type="button"
          class="ui-focus min-w-0 appearance-none truncate border-0 bg-transparent px-2.5 text-xs"
          :class="tab.path === tabStore.activePath && 'font-medium'"
          :aria-current="tab.path === tabStore.activePath ? 'page' : undefined"
          @click="navigate(tab.path)"
        >
          {{ tab.title }}
        </button>
        <button
          v-if="tab.closable"
          type="button"
          class="ui-focus mr-1 flex size-5 appearance-none items-center justify-center rounded-sm border-0 bg-transparent text-muted-foreground transition-colors duration-ui hover:bg-secondary hover:text-foreground"
          :aria-label="`关闭 ${tab.title}`"
          @click.stop="closeTab(tab.path)"
        >
          <component :is="iconMap.close" class="size-3" />
        </button>
      </div>
    </div>
    <div class="flex shrink-0 items-center pl-2">
      <DropdownMenu :items="actionOptions" align="end" @select="handleAction">
        <template #trigger>
          <Button variant="ghost" size="icon" aria-label="页签操作" title="页签操作">
            <component :is="iconMap.menu" class="size-4" />
          </Button>
        </template>
      </DropdownMenu>
    </div>
  </div>
</template>
