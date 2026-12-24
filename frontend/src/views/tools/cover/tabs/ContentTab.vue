<script setup lang="ts">
import { computed } from 'vue'
import Input from '@/components/ui/input/Input.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import CoverSwitch from '../components/CoverSwitch.vue'
import { useCoverStore } from '../store/cover'

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)

function update(patch: Partial<typeof s.value>) {
  coverStore.update(patch)
}
</script>

<template>
  <div class="flex flex-col gap-5">
    <label class="flex flex-col gap-2 text-sm">
      <span class="font-medium text-foreground">主标题</span>
      <Textarea
        :model-value="s.title"
        rows="3"
        placeholder="输入主标题，回车可在任意位置换行"
        class="resize-y"
        @update:model-value="(v) => update({ title: v ?? '' })"
      />
    </label>
    <label class="flex flex-col gap-2 text-sm">
      <span class="font-medium text-foreground">副标题</span>
      <Textarea
        :model-value="s.subtitle"
        rows="2"
        placeholder="输入副标题，回车可在任意位置换行"
        class="resize-y"
        @update:model-value="(v) => update({ subtitle: v ?? '' })"
      />
    </label>
    <label class="flex flex-col gap-2 text-sm">
      <span class="font-medium text-foreground">顶部角标文案</span>
      <Input
        :model-value="s.badgeText"
        placeholder="可选，如：热点解析 / 新手必看"
        @update:model-value="(v) => update({ badgeText: String(v ?? '') })"
      />
    </label>
    <div class="border-t border-border pt-4">
      <CoverSwitch
        :model-value="s.badgeVisible"
        label="显示角标"
        @update:model-value="(v) => update({ badgeVisible: v })"
      />
    </div>
  </div>
</template>
