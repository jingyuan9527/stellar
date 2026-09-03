import { ref, computed } from 'vue'
import type { Router, RouteRecordRaw } from 'vue-router'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/store/auth'
import { useMenuStore } from '@/store/menu'
import { useMessage } from 'naive-ui'
import { routes } from '@/router'
import { iconMap } from '@/utils/icons'
import { pullMemos } from '@/api/memos'

export interface Command {
  id: string
  title: string
  group: string
  icon?: string
  action: () => void | Promise<void>
}

// ===== 模块级单例状态（App 与 CommandPalette 组件共享） =====
const open = ref(false)
const query = ref('')
const activeIndex = ref(0)

let router: Router
let authStore: ReturnType<typeof useAuthStore>
let menuStore: ReturnType<typeof useMenuStore>
let message: ReturnType<typeof useMessage>
let installed = false

let allCommands = computed<Command[]>(() => [])
let filtered = computed<Command[]>(() => [])

function joinPath(parent: string, child: string) {
  if (child.startsWith('/')) return child
  const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
  return `${base}/${child}`
}

/** 由静态路由递归提取可跳转叶子页面，按登录态/管理员/游客可见性过滤。 */
function buildNavCommands(): Command[] {
  const isLogin = authStore.isLogin
  const isAdmin = authStore.isAdmin
  const publicKeys = menuStore.publicKeys
  const result: Command[] = []
  const root = routes.find((r) => r.name === 'Root')
  if (!root?.children) return result
  const walk = (records: RouteRecordRaw[], parentPath: string, group: string) => {
    for (const r of records) {
      if ((r.meta as any)?.hidden) continue
      const fullPath = joinPath(parentPath, r.path)
      const visibleChildren = (r.children ?? []).filter((c) => !(c.meta as any)?.hidden)
      if (visibleChildren.length > 0) {
        walk(visibleChildren, fullPath, ((r.meta as any)?.title as string) || group)
        continue
      }
      if (!isLogin) {
        const pub = (r.meta as any)?.requiresAuth === false || publicKeys.includes(fullPath)
        if (!pub) continue
      }
      if ((r.meta as any)?.requiresAdmin && !isAdmin) continue
      result.push({
        id: `nav:${fullPath}`,
        title: ((r.meta as any)?.title as string) || (r.name as string) || r.path,
        group,
        icon: (r.meta as any)?.icon,
        action: () => { router.push(fullPath) },
      })
    }
  }
  walk(root.children, '', '')
  return result
}

const actionCommands: Command[] = [
  {
    id: 'action:new-ai-chat',
    title: '新建 AI 对话',
    group: '动作',
    icon: 'chatbubble',
    action: () => { router.push('/ai/chat') },
  },
  {
    id: 'action:sync-memos',
    title: '立即同步备忘',
    group: '动作',
    icon: 'sync',
    action: async () => {
      try {
        await pullMemos()
        message.success('已触发备忘同步')
      } catch {
        message.error('同步失败')
      }
    },
  },
]

/** 在 setup 上下文内安装：捕获 router/store/message（useMessage 需处于 NMessageProvider 子孙）。 */
export function installCommandPalette() {
  if (installed) return
  router = useRouter()
  authStore = useAuthStore()
  menuStore = useMenuStore()
  message = useMessage()
  installed = true
  allCommands = computed<Command[]>(() => [...actionCommands, ...buildNavCommands()])
  filtered = computed<Command[]>(() => {
    const q = query.value.trim().toLowerCase()
    if (!q) return allCommands.value
    return allCommands.value.filter(
      (c) => c.title.toLowerCase().includes(q) || c.group.toLowerCase().includes(q),
    )
  })
}

export function useCommandPalette() {
  function toggle() {
    open.value = !open.value
    if (open.value) {
      query.value = ''
      activeIndex.value = 0
    }
  }
  function close() {
    open.value = false
  }
  function run(cmd: Command) {
    Promise.resolve(cmd.action()).finally(() => close())
  }
  function move(delta: number) {
    const len = filtered.value.length
    if (len === 0) return
    activeIndex.value = (activeIndex.value + delta + len) % len
  }
  function onGlobalKeydown(e: KeyboardEvent) {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
      e.preventDefault()
      toggle()
    }
  }
  return { open, query, activeIndex, filtered, toggle, close, run, move, onGlobalKeydown, iconMap }
}
