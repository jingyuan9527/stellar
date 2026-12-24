<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { generateMenus, type ShellMenuItem } from '@/composables/useMenu'
import { useAuthStore } from '@/store/auth'
import { useMenuStore } from '@/store/menu'
import { iconMap } from '@/utils/icons'
import LayoutMenuItem from './LayoutMenuItem.vue'

const props = withDefaults(defineProps<{ collapsed?: boolean }>(), {
  collapsed: false,
})
const emit = defineEmits<{ select: [key: string] }>()

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const menuStore = useMenuStore()
const activePath = computed(() => route.path)

function withIcons(items: ShellMenuItem[]): ShellMenuItem[] {
  return items.map((item) => {
    return {
      ...item,
      iconComponent: item.icon ? iconMap[item.icon] : undefined,
      children: withIcons(item.children),
    }
  })
}

const menuItems = computed<ShellMenuItem[]>(() => {
  const generated = generateMenus(authStore.isLogin, menuStore.publicKeys, authStore.isAdmin)
  return withIcons(generated)
})

onMounted(() => {
  if (!authStore.isLogin) menuStore.loadPublicConfig()
})

function handleSelect(key: string) {
  if (key && !key.includes('#')) router.push(key)
  emit('select', key)
}

function handleOpen(key: string) {
  document.dispatchEvent(new CustomEvent('stellar:menu-open', { detail: key }))
}
</script>

<template>
  <nav
    class="min-h-0 flex-1 px-3 py-2"
    :class="props.collapsed ? 'overflow-visible' : 'overflow-y-auto ui-scrollbar'"
    aria-label="主导航"
  >
    <ul class="m-0 flex list-none flex-col gap-0.5 p-0">
      <LayoutMenuItem
        v-for="item in menuItems"
        :key="item.key"
        :item="item"
        :active-path="activePath"
        :collapsed="props.collapsed"
        @select="handleSelect"
        @open="handleOpen"
      />
    </ul>
  </nav>
</template>
