<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Input from '@/components/ui/input/Input.vue'
import { installCommandPalette, useCommandPalette, type Command } from '@/composables/useCommandPalette'

installCommandPalette()
const { open, query, activeIndex, filtered, close, run, move, iconMap } = useCommandPalette()
const inputRef = ref<HTMLInputElement | null>(null)

watch(open, async (visible) => {
  if (visible) {
    activeIndex.value = 0
    await nextTick()
    inputRef.value?.focus()
  }
})

watch(query, () => {
  activeIndex.value = 0
})

const grouped = computed(() => {
  const groups: { name: string; items: (Command & { _index: number })[] }[] = []
  filtered.value.forEach((command, index) => {
    let group = groups.find((item) => item.name === command.group)
    if (!group) {
      group = { name: command.group, items: [] }
      groups.push(group)
    }
    group.items.push({ ...command, _index: index })
  })
  return groups
})

function onInputKeydown(event: KeyboardEvent) {
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    move(1)
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    move(-1)
  } else if (event.key === 'Enter') {
    event.preventDefault()
    const command = filtered.value[activeIndex.value]
    if (command) run(command)
  } else if (event.key === 'Escape') {
    event.preventDefault()
    close()
  }
}
</script>

<template>
  <Dialog v-model:open="open" title="命令面板" description="搜索并跳转到页面或执行操作。" class="max-w-xl">
    <div class="flex flex-col gap-3">
      <Input
        ref="inputRef"
        v-model="query"
        placeholder="输入命令或页面名…（Ctrl / ⌘ + K）"
        aria-label="搜索命令"
        @keydown="onInputKeydown"
      />
      <div class="flex max-h-[52vh] flex-col gap-0.5 overflow-y-auto ui-scrollbar">
        <template v-for="group in grouped" :key="group.name">
          <div class="px-2 pb-1 pt-2 text-xs font-medium text-muted-foreground">{{ group.name }}</div>
          <button
            v-for="item in group.items"
            :key="item.id"
            type="button"
            class="ui-focus flex items-center gap-2 rounded-md border border-solid border-transparent px-2.5 py-2 text-left text-sm transition-colors duration-ui"
            :class="item._index === activeIndex
              ? 'bg-accent text-accent-foreground'
              : 'text-foreground hover:bg-muted'"
            @mouseenter="activeIndex = item._index"
            @click="run(item)"
          >
            <component :is="iconMap[item.icon ?? '']" v-if="item.icon && iconMap[item.icon ?? '']" class="size-4 shrink-0" />
            <span class="min-w-0 flex-1 truncate">{{ item.title }}</span>
          </button>
        </template>
        <p v-if="filtered.length === 0" class="m-0 px-2 py-4 text-center text-sm text-muted-foreground">
          无匹配命令
        </p>
      </div>
      <p class="m-0 text-xs text-muted-foreground">↑↓ 选择</p>
    </div>
  </Dialog>
</template>
