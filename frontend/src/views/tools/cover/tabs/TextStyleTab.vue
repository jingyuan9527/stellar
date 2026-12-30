<script setup lang="ts">
import { computed } from 'vue'
import { useCoverStore } from '../store/cover'
import { fontPresets } from '../lib/fontPresets'

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)

function update(patch: Partial<typeof s.value>) {
  coverStore.update(patch)
}
</script>

<template>
  <div class="flex flex-col gap-5">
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
  </div>
</template>
