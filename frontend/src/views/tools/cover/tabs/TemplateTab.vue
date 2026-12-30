<script setup lang="ts">
import { computed } from 'vue'
import Input from '@/components/ui/input/Input.vue'
import { useCoverStore } from '../store/cover'
import { templates } from '../lib/templates'
import CoverLinesEditor from '../components/CoverLinesEditor.vue'
import CoverSwitch from '../components/CoverSwitch.vue'

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)

function update(patch: Partial<typeof s.value>) {
  coverStore.update(patch)
}
</script>

<template>
  <div class="flex flex-col gap-5">
    <div>
      <h3 class="mb-2 text-sm font-medium">排版模板</h3>
      <div class="flex flex-col gap-2">
        <button
          v-for="t in templates"
          :key="t.id"
          type="button"
          class="ui-focus rounded-md border border-solid px-3 py-2.5 text-left transition-colors duration-ui"
          :class="s.templateId === t.id ? 'border-primary bg-accent' : 'border-border hover:bg-muted'"
          :aria-pressed="s.templateId === t.id"
          @click="update({ templateId: t.id })"
        >
          <div class="text-sm font-semibold">{{ t.name }}</div>
          <div class="mt-0.5 text-xs leading-5 text-muted-foreground">{{ t.desc }}</div>
        </button>
      </div>
    </div>

    <div class="border-t border-border pt-4">
      <CoverLinesEditor block="title" />
    </div>

    <div class="border-t border-border pt-4">
      <CoverLinesEditor block="subtitle" />
    </div>

    <div class="flex flex-col gap-3 border-t border-border pt-4">
      <label class="flex flex-col gap-2 text-sm">
        <span class="font-medium text-foreground">顶部角标文案</span>
        <Input
          :model-value="s.badgeText"
          placeholder="可选，如：热点解析 / 新手必看"
          @update:model-value="(v) => update({ badgeText: String(v ?? '') })"
        />
      </label>
      <CoverSwitch
        :model-value="s.badgeVisible"
        label="显示角标"
        @update:model-value="(v) => update({ badgeVisible: v })"
      />
    </div>
  </div>
</template>
