<script setup lang="ts">
import { computed } from 'vue'
import { useCoverStore } from '../store/cover'
import { templates } from '../lib/templates'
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
      <CoverRange
        :model-value="s.strokeWidth"
        label="描边强度"
        :min="0"
        :max="8"
        :step="0.5"
        :value-text="`${s.strokeWidth}px`"
        @update:model-value="(v) => update({ strokeWidth: v })"
      />
    </div>

    <CoverColorField
      :model-value="s.strokeColor"
      label="描边颜色"
      @update:model-value="(v) => update({ strokeColor: v })"
    />

    <div class="border-t border-border pt-4">
      <CoverRange
        :model-value="s.shadowStrength"
        label="阴影强度"
        :min="0"
        :max="100"
        :value-text="`${s.shadowStrength}`"
        @update:model-value="(v) => update({ shadowStrength: v })"
      />
    </div>

    <CoverRange
      :model-value="s.glowStrength"
      label="发光强度"
        :min="0"
        :max="100"
      :value-text="`${s.glowStrength}`"
      @update:model-value="(v) => update({ glowStrength: v })"
    />
  </div>
</template>
