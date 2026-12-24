<script setup lang="ts">
import Drawer from '@/components/ui/drawer/Drawer.vue'
import { useThemeStore } from '@/store/theme'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ 'update:show': [value: boolean] }>()
const themeStore = useThemeStore()

const show = computed({
  get: () => props.show,
  set: (value: boolean) => emit('update:show', value),
})

const presetColors = ['#334a32', '#506b47', '#708c5e', '#7a9c30', '#8b5cf6', '#f0a020', '#d03050']
</script>

<template>
  <Drawer v-model:open="show" title="主题配置" side="right">
    <div class="flex flex-col gap-7">
      <section class="flex flex-col gap-3">
        <h3 class="m-0 text-sm font-semibold">显示</h3>
        <label class="flex cursor-pointer items-center justify-between gap-4 text-sm">
          <span>暗黑模式</span>
          <input
            type="checkbox"
            role="switch"
            class="ui-focus h-4 w-4 accent-primary"
            :checked="themeStore.darkMode"
            @change="themeStore.toggleDarkMode()"
          />
        </label>
        <label class="flex cursor-pointer items-center justify-between gap-4 text-sm">
          <span>折叠侧栏</span>
          <input
            type="checkbox"
            role="switch"
            class="ui-focus h-4 w-4 accent-primary"
            :checked="themeStore.siderCollapsed"
            @change="themeStore.toggleSiderCollapsed()"
          />
        </label>
      </section>

      <section class="flex flex-col gap-3">
        <h3 class="m-0 text-sm font-semibold">主题色</h3>
        <div class="flex flex-wrap gap-3" role="group" aria-label="预设主题色">
          <button
            v-for="color in presetColors"
            :key="color"
            type="button"
            class="ui-focus size-7 rounded-full border-2 border-solid transition-transform duration-ui hover:scale-105"
            :class="themeStore.primaryColor === color ? 'border-foreground' : 'border-transparent'"
            :style="{ backgroundColor: color }"
            :aria-label="`选择主题色 ${color}`"
            :aria-pressed="themeStore.primaryColor === color"
            @click="themeStore.setPrimaryColor(color)"
          />
        </div>
        <label class="flex items-center justify-between gap-4 text-sm">
          <span>自定义颜色</span>
          <input
            type="color"
            class="ui-focus size-8 cursor-pointer rounded border border-solid border-border bg-transparent p-0"
            :value="themeStore.primaryColor"
            aria-label="自定义主题色"
            @input="themeStore.setPrimaryColor(($event.target as HTMLInputElement).value)"
          />
        </label>
      </section>
    </div>
  </Drawer>
</template>
