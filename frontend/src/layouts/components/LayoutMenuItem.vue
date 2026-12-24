<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { iconMap } from '@/utils/icons'
import type { ShellMenuItem } from '@/composables/useMenu'

const props = defineProps<{
  item: ShellMenuItem
  activePath: string
  collapsed: boolean
  nested?: boolean
}>()
const emit = defineEmits<{ select: [key: string]; open: [key: string] }>()

const hasChildren = computed(() => props.item.children.length > 0)
const isActive = computed(() => !props.item.group && props.item.key === props.activePath)
const hasActiveChild = computed(() =>
  props.item.children.some(
    (child) => child.key === props.activePath || child.children.some((leaf) => leaf.key === props.activePath),
  ),
)

const open = ref(hasActiveChild.value)
watch(hasActiveChild, (active) => {
  if (active) open.value = true
})

function toggle() {
  open.value = !open.value
  if (open.value) emit('open', props.item.key)
}

function onMenuOpen(event: Event) {
  const key = (event as CustomEvent<string>).detail
  if (key !== props.item.key && props.item.children.length > 0) open.value = false
}

onMounted(() => document.addEventListener('stellar:menu-open', onMenuOpen))
onBeforeUnmount(() => document.removeEventListener('stellar:menu-open', onMenuOpen))

function onLeafClick() {
  emit('select', props.item.key)
}

const itemClass = computed(() => [
  'ui-focus relative flex min-h-9 w-full appearance-none items-center gap-2 rounded-md border border-solid border-transparent bg-transparent px-2.5 py-1.5 text-left text-sm no-underline transition-colors duration-ui',
  props.nested
    ? (isActive.value ? 'font-medium text-foreground' : 'text-muted-foreground hover:text-foreground')
    : (isActive.value
        ? 'font-medium text-foreground'
        : 'text-muted-foreground hover:bg-card/60 hover:text-foreground'),
])

const parentClass = computed(() => [
  'ui-focus flex min-h-9 w-full appearance-none items-center gap-2 rounded-md border border-solid border-transparent bg-transparent px-2.5 py-1.5 text-left text-sm no-underline transition-colors duration-ui',
  hasActiveChild.value
    ? 'bg-card/55 font-medium text-foreground'
    : 'text-muted-foreground hover:bg-card/50 hover:text-foreground',
])

const iconClass = 'size-4 shrink-0'
</script>

<template>
  <li v-if="item.group" class="mt-4 list-none first:mt-1">
    <div
      v-if="!props.collapsed"
      class="px-2.5 pb-1.5 pt-1 text-[11px] font-medium tracking-[0.12em] text-muted-foreground/85"
    >
      {{ item.label }}
    </div>
    <ul class="m-0 flex list-none flex-col gap-0.5 p-0">
      <LayoutMenuItem
        v-for="child in item.children"
        :key="child.key"
        :item="child"
        :active-path="props.activePath"
        :collapsed="props.collapsed"
        :nested="props.nested"
        @select="emit('select', $event)"
      />
    </ul>
  </li>

  <li v-else-if="!hasChildren" class="relative list-none">
    <RouterLink
      v-if="props.collapsed"
      :to="item.key"
      :class="itemClass"
      class="justify-center px-0"
      :title="item.label"
      :aria-label="item.label"
      :aria-current="isActive ? 'page' : undefined"
      @click="onLeafClick"
    >
      <component :is="item.iconComponent || iconMap.grid" :class="iconClass" />
    </RouterLink>
    <RouterLink
      v-else
      :to="item.key"
      :class="itemClass"
      :aria-current="isActive ? 'page' : undefined"
      @click="onLeafClick"
    >
      <component :is="item.iconComponent || iconMap.grid" :class="iconClass" />
      <span class="min-w-0 flex-1 truncate">{{ item.label }}</span>
    </RouterLink>
    <span
      v-if="props.nested && isActive"
      class="pointer-events-none absolute left-[-1.05rem] top-1/2 size-1.5 -translate-y-1/2 rounded-full bg-primary"
      aria-hidden="true"
    />
  </li>

  <li v-else class="list-none">
    <details v-if="props.collapsed" class="group/side relative">
      <summary
        class="ui-focus flex min-h-9 cursor-pointer list-none items-center justify-center rounded-md border border-solid border-transparent px-0 py-2 text-muted-foreground transition-colors duration-ui hover:bg-muted hover:text-foreground"
        :title="item.label"
        :aria-label="item.label"
      >
        <component :is="item.iconComponent || iconMap.grid" :class="iconClass" />
      </summary>
      <div class="absolute left-full top-0 z-50 ml-2 hidden w-56 rounded-lg border border-solid border-border bg-popover p-1.5 text-popover-foreground shadow-ui group-open/side:block">
        <div class="px-2.5 py-1.5 text-xs font-medium text-muted-foreground">{{ item.label }}</div>
        <ul class="m-0 flex list-none flex-col gap-0.5 p-0">
          <LayoutMenuItem
            v-for="child in item.children"
            :key="child.key"
            :item="child"
            :active-path="props.activePath"
            :collapsed="false"
            @select="emit('select', $event)"
          />
        </ul>
      </div>
    </details>

    <template v-else>
      <button
        type="button"
        :class="parentClass"
        :aria-expanded="open"
        aria-haspopup="true"
        @click="toggle"
      >
        <component :is="item.iconComponent || iconMap.grid" :class="iconClass" />
        <span class="min-w-0 flex-1 truncate">{{ item.label }}</span>
        <component
          :is="iconMap.arrowDown"
          :class="['size-3.5 shrink-0 transition-transform duration-ui', open && 'rotate-180']"
        />
      </button>
      <ul
        v-show="open"
        class="m-0 ml-3 flex list-none flex-col gap-0.5 border-0 bg-transparent py-0.5 pl-3"
      >
        <LayoutMenuItem
          v-for="child in item.children"
          :key="child.key"
          :item="child"
          :active-path="props.activePath"
          :collapsed="false"
          :nested="true"
          @select="emit('select', $event)"
        />
      </ul>
    </template>
  </li>
</template>
