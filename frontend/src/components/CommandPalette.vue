<script setup lang="ts">
import { watch, nextTick, ref, computed } from 'vue'
import { NModal, NInput } from 'naive-ui'
import { installCommandPalette, useCommandPalette, type Command } from '@/composables/useCommandPalette'

// 必须在 setup 内（NMessageProvider 子孙）安装，以捕获 message/router
installCommandPalette()
const { open, query, activeIndex, filtered, close, run, move, iconMap } = useCommandPalette()

const inputRef = ref<InstanceType<typeof NInput> | null>(null)

watch(open, async (v) => {
  if (v) {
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
  filtered.value.forEach((cmd, idx) => {
    let g = groups.find((x) => x.name === cmd.group)
    if (!g) {
      g = { name: cmd.group, items: [] }
      groups.push(g)
    }
    g.items.push({ ...cmd, _index: idx })
  })
  return groups
})

function onInputKeydown(e: KeyboardEvent) {
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    move(1)
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    move(-1)
  } else if (e.key === 'Enter') {
    e.preventDefault()
    const cmd = filtered.value[activeIndex.value]
    if (cmd) run(cmd)
  } else if (e.key === 'Escape') {
    e.preventDefault()
    close()
  }
}
</script>

<template>
  <NModal
    v-model:show="open"
    preset="card"
    title="命令面板"
    :bordered="false"
    style="width: min(92vw, 560px)"
  >
    <div class="cmdk">
      <NInput
        ref="inputRef"
        v-model:value="query"
        placeholder="输入命令或页面名…（Ctrl / ⌘ + K 唤开）"
        clearable
        @keydown="onInputKeydown"
      />
      <div class="cmdk-list">
        <template v-for="g in grouped" :key="g.name">
          <div class="cmdk-group">{{ g.name }}</div>
          <div
            v-for="item in g.items"
            :key="item.id"
            class="cmdk-item"
            :class="{ active: item._index === activeIndex }"
            @mouseenter="activeIndex = item._index"
            @click="run(item)"
          >
            <component :is="iconMap[item.icon ?? '']" v-if="item.icon && iconMap[item.icon ?? '']" class="cmdk-ico" />
            <span class="cmdk-title">{{ item.title }}</span>
          </div>
        </template>
        <div v-if="filtered.length === 0" class="cmdk-empty">无匹配命令</div>
      </div>
      <div class="cmdk-foot">↑↓ 选择 · Enter 执行 · Esc 关闭</div>
    </div>
  </NModal>
</template>

<style scoped>
.cmdk {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.cmdk-list {
  max-height: 52vh;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.cmdk-group {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  padding: 6px 8px 2px;
}
.cmdk-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
  font-size: var(--fs-md);
  color: var(--c-text-1);
}
.cmdk-item.active {
  background: color-mix(in srgb, var(--c-brand) 14%, transparent);
  color: var(--c-brand);
}
.cmdk-ico {
  font-size: var(--fs-xl);
  flex-shrink: 0;
}
.cmdk-empty {
  padding: 16px;
  text-align: center;
  color: var(--c-text-3);
  font-size: var(--fs-sm);
}
.cmdk-foot {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}
</style>
