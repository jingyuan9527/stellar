<script setup lang="ts">
import { computed } from 'vue'
import { useCoverStore } from '../store/cover'
import { colorPresets } from '../lib/colorPresets'
import { fontPresets } from '../lib/fontPresets'
import CoverRange from '../components/CoverRange.vue'
import CoverColorField from '../components/CoverColorField.vue'

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)

function update(patch: Partial<typeof s.value>) {
  coverStore.update(patch)
}
</script>

<template>
  <div class="flex flex-col gap-5">
    <CoverColorField
      :model-value="s.titleColor"
      label="主标题颜色"
      @update:model-value="(v) => update({ titleColor: v, badgeColor: v })"
    />
    <CoverColorField
      :model-value="s.subtitleColor"
      label="副标题颜色"
      @update:model-value="(v) => update({ subtitleColor: v })"
    />

    <div>
      <h3 class="mb-2 text-sm font-medium">文字色预设</h3>
      <div class="grid grid-cols-3 gap-2">
        <button
          v-for="p in colorPresets"
          :key="p.id"
          type="button"
          class="ui-focus rounded-md border border-solid border-border p-1.5 text-left transition-colors duration-ui hover:bg-muted"
          @click="update({ titleColor: p.title, subtitleColor: p.subtitle, badgeColor: p.title })"
        >
          <div class="flex gap-1">
            <div class="h-7 flex-1 rounded-sm" :style="{ background: p.title }" />
            <div class="h-7 flex-1 rounded-sm" :style="{ background: p.subtitle }" />
          </div>
          <div class="mt-1.5 text-xs text-muted-foreground">{{ p.name }}</div>
        </button>
      </div>
    </div>

    <div>
      <h3 class="mb-2 text-sm font-medium">字体预设</h3>
      <div class="flex flex-col gap-2">
        <button
          v-for="f in fontPresets"
          :key="f.id"
          type="button"
          class="ui-focus rounded-md border border-solid px-3 py-2.5 text-left transition-colors duration-ui"
          :class="s.fontPresetId === f.id ? 'border-primary bg-accent' : 'border-border hover:bg-muted'"
          :aria-pressed="s.fontPresetId === f.id"
          @click="update({ fontPresetId: f.id })"
        >
          <div class="text-sm font-semibold">{{ f.name }}</div>
          <div class="mt-0.5 text-xs leading-5 text-muted-foreground">{{ f.desc }}</div>
        </button>
      </div>
    </div>

    <div class="border-t border-border pt-4">
      <CoverRange
        :model-value="s.titleFontsize"
        label="主标题字号"
        :min="0"
        :max="120"
        :value-text="s.titleFontsize === 0 ? '自适应' : `${s.titleFontsize}px`"
        @update:model-value="(v) => update({ titleFontsize: v })"
      />
    </div>
    <CoverRange
      :model-value="s.subtitleFontsize"
      label="副标题字号"
      :min="0"
      :max="60"
      :value-text="s.subtitleFontsize === 0 ? '自适应' : `${s.subtitleFontsize}px`"
      @update:model-value="(v) => update({ subtitleFontsize: v })"
    />
  </div>
</template>
