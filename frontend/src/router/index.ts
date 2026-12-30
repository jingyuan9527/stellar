import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/store/auth'
import { useTabStore } from '@/store/tab'
import { useMenuStore } from '@/store/menu'

const Layout = () => import('@/layouts/BasicLayout.vue')

export const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', requiresAuth: false },
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/register/index.vue'),
    meta: { title: '注册', requiresAuth: false },
  },
  {
    path: '/forgot-password',
    name: 'ForgotPassword',
    component: () => import('@/views/forgot-password/index.vue'),
    meta: { title: '找回密码', requiresAuth: false, hidden: true },
  },
  {
    path: '/',
    name: 'Root',
    component: Layout,
    redirect: '/home',
    meta: { requiresAuth: true },
    children: [
      {
        path: 'home',
        name: 'Home',
        component: () => import('@/views/home/index.vue'),
        meta: { title: '首页', icon: 'home', order: 0, requiresAuth: false, navGroup: '总览', navTitle: '首页', navOrder: 0 },
      },
      {
        path: 'about',
        name: 'About',
        component: () => import('@/views/about/index.vue'),
        meta: { title: '关于我', icon: 'about', order: 100, requiresAuth: false, navGroup: '总览', navTitle: '关于我', navOrder: 2 },
      },
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '仪表盘', icon: 'dashboard', order: 1, affix: true, navGroup: '总览', navTitle: '工作台', navOrder: 1 },
      },
      {
        path: 'ai',
        name: 'AI',
        redirect: '/ai/chat',
        meta: { title: 'AI创作', icon: 'create', order: 3, navGroup: '创作', navTitle: 'AI 创作', navOrder: 1 },
        children: [
          {
            path: '/ai/chat',
            name: 'AiChat',
            component: () => import('@/views/ai/chat/index.vue'),
            meta: { title: '聊天', icon: 'chatbubble', order: 1, requiresAuth: false, group: '创作', description: '与 AI 多轮对话，支持流式输出', navGroup: '创作', navParent: 'AI 创作', navOrder: 1 },
          },
          {
            path: '/ai/copy',
            name: 'AiCopy',
            component: () => import('@/views/ai/copy/index.vue'),
            meta: { title: '文案工具', icon: 'log', order: 2, group: '创作', description: 'AI 文案创作，内置多套模板', navGroup: '创作', navParent: 'AI 创作', navOrder: 2 },
          },
          {
            path: '/ai/image',
            name: 'AiImage',
            component: () => import('@/views/ai/image/index.vue'),
            meta: { title: '图片生成', icon: 'image', order: 3, requiresAuth: false, group: '创作', description: 'AI 文生图，多尺寸比例', navGroup: '创作', navParent: 'AI 创作', navOrder: 3 },
          },
          {
            path: '/ai/video',
            name: 'AiVideo',
            component: () => import('@/views/ai/video/index.vue'),
            meta: { title: '视频生成', icon: 'play', order: 4, group: '创作', description: 'AI 文生视频，异步任务', navGroup: '创作', navParent: 'AI 创作', navOrder: 4 },
          },
          {
            path: '/ai/tts',
            name: 'AiTts',
            component: () => import('@/views/ai/tts/index.vue'),
            meta: { title: '语音合成', icon: 'volume', order: 5, requiresAuth: false, group: '创作', description: 'Edge / AI 双引擎语音合成', navGroup: '创作', navParent: 'AI 创作', navOrder: 5 },
          },
          {
            path: '/ai/template',
            name: 'AiTemplate',
            component: () => import('@/views/ai/template/index.vue'),
            meta: { title: '模板管理', icon: 'palette', order: 6, group: '管理', navGroup: '系统', navParent: 'AI 管理', navOrder: 1 },
          },
          {
            path: '/ai/sessions',
            name: 'AiSessions',
            component: () => import('@/views/ai/sessions/index.vue'),
            meta: { title: '会话管理', icon: 'timer', order: 7, group: '管理', requiresAdmin: true, navGroup: '系统', navParent: 'AI 管理', navOrder: 2 },
          },
          {
            path: '/ai/memory',
            name: 'AiMemory',
            component: () => import('@/views/ai/memory/index.vue'),
            meta: { title: '长期记忆', icon: 'bulb', order: 8, group: '管理', requiresAdmin: true, navGroup: '知识', navParent: '知识图谱', navOrder: 2 },
          },
          {
            path: '/ai/knowledge',
            name: 'AiKnowledge',
            component: () => import('@/views/ai/knowledge/index.vue'),
            meta: { title: '知识库', icon: 'book', order: 9, group: '管理', requiresAdmin: true, navGroup: '知识', navParent: '知识图谱', navOrder: 1 },
          },
          {
            path: '/ai/persona',
            name: 'AiPersona',
            component: () => import('@/views/ai/persona/index.vue'),
            meta: { title: '人设管理', icon: 'persona', order: 10, group: '管理', requiresAdmin: true, navGroup: '系统', navParent: 'AI 管理', navOrder: 4 },
          },
          {
            path: '/ai/rag-eval',
            name: 'AiRagEval',
            component: () => import('@/views/ai/rag-eval/index.vue'),
            meta: { title: 'RAG 评估', icon: 'trophy', order: 11, group: '管理', requiresAdmin: true, navGroup: '知识', navParent: '知识图谱', navOrder: 3 },
          },
          {
            path: '/ai/config',
            name: 'AiConfig',
            component: () => import('@/views/ai/config/index.vue'),
            meta: { title: '模型配置', icon: 'sparkles', order: 12, group: '管理', requiresAdmin: true, navGroup: '系统', navParent: 'AI 管理', navOrder: 5 },
          },
          {
            path: '/ai/vector',
            name: 'AiVectorStore',
            component: () => import('@/views/ai/vector/index.vue'),
            meta: { title: '向量库', icon: 'server', order: 13, group: '管理', requiresAdmin: true, navGroup: '系统', navParent: 'AI 管理', navOrder: 6 },
          },
        ],
      },
      {
        path: 'weekly',
        name: 'Weekly',
        component: () => import('@/views/weekly/index.vue'),
        meta: { title: '周报', icon: 'calendar', order: 4, description: '工作速记，每周五自动总结周报', navGroup: '知识', navParent: '笔记与收集', navOrder: 3 },
      },
      {
        path: 'tools',
        name: 'Tools',
        redirect: '/tools/cover',
        meta: { title: '实用工具', icon: 'tools', order: 5, navGroup: '工具', navTitle: '效率工具', navOrder: 1 },
        children: [
          {
            path: 'cover',
            name: 'ToolsCover',
            component: () => import('@/views/tools/cover/index.vue'),
            meta: { title: '封面工具', icon: 'image', order: 1, description: '在线封面设计与草稿', navGroup: '创作', navTitle: '封面工具', navOrder: 2 },
          },
          {
            path: 'json',
            name: 'ToolsJson',
            component: () => import('@/views/tools/json/index.vue'),
            meta: { title: 'JSON 格式化', icon: 'json', order: 2, description: 'JSON 解析、格式化与压缩', navGroup: '工具', navParent: '效率工具', navOrder: 1, fixedWorkbench: true },
          },
        ],
      },
      {
        path: 'game',
        name: 'Game',
        redirect: '/game/math',
        meta: { title: '游戏', icon: 'game', order: 6, navGroup: '工具', navParent: '效率工具', navOrder: 3 },
        children: [
          {
            path: 'math',
            name: 'GameMath',
            component: () => import('@/views/game/math/index.vue'),
            meta: { title: '数学游戏', icon: 'calculator', order: 1, requiresAuth: false, description: '十以内加减法记忆游戏', navGroup: '工具', navParent: '效率工具', navOrder: 2 },
          },
          {
            path: 'conch',
            name: 'GameConch',
            component: () => import('@/views/game/conch/index.vue'),
            meta: { title: '神奇海螺', icon: 'conch', order: 2, requiresAuth: false, fullScreen: true, description: '海绵宝宝占卜道具', navGroup: '工具', navParent: '效率工具', navOrder: 3 },
          },
          {
            path: 'conch/share/:token',
            name: 'GameConchShare',
            component: () => import('@/views/game/conch-share/index.vue'),
            meta: { title: '海螺分享', hidden: true, requiresAuth: false },
          },
          {
            path: 'conch-admin',
            name: 'GameConchAdmin',
            component: () => import('@/views/game/conch-admin/index.vue'),
            meta: { title: '海螺管理', icon: 'conch', order: 3, requiresAdmin: true, navGroup: '工具', navParent: '效率工具', navOrder: 4 },
          },
        ],
      },
      {
        path: 'shop',
        name: 'Shop',
        redirect: '/shop/products',
        meta: { title: '虚拟商品', icon: 'shop', order: 8, navGroup: '工具', navTitle: '商品与兑换', navOrder: 2 },
        children: [
          {
            path: 'products',
            name: 'ShopProducts',
            component: () => import('@/views/shop/products/index.vue'),
            meta: { title: '商品浏览', icon: 'storefront', order: 1, requiresAuth: false, description: '虚拟商品浏览与下单', navGroup: '工具', navParent: '商品与兑换', navOrder: 1 },
          },
          {
            path: 'orders',
            name: 'ShopOrders',
            component: () => import('@/views/shop/orders/index.vue'),
            meta: { title: '我的订单', icon: 'receipt', order: 2, description: '订单列表与卡密回看', navGroup: '工具', navParent: '商品与兑换', navOrder: 2 },
          },
          {
            path: 'consume',
            name: 'ShopConsume',
            component: () => import('@/views/shop/consume/index.vue'),
            meta: { title: '卡密兑换', icon: 'key', order: 3, description: '前台自助兑换卡密', navGroup: '工具', navParent: '商品与兑换', navOrder: 3 },
          },
          {
            path: 'admin',
            name: 'ShopAdmin',
            component: () => import('@/views/shop/admin/index.vue'),
            meta: { title: '商品管理', icon: 'settings', order: 4, description: '商品/卡密/订单/核销管理', requiresAdmin: true, navGroup: '工具', navParent: '商品与兑换', navOrder: 4 },
          },
        ],
      },
      {
        path: 'memos',
        name: 'Memos',
        component: () => import('@/views/memos/index.vue'),
        meta: { title: 'Memos', icon: 'sync', order: 7, requiresAdmin: true, fixedWorkbench: true, navGroup: '知识', navParent: '笔记与收集', navOrder: 2, navTitle: 'Memos 同步' },
      },
      {
        path: 'inbox',
        name: 'Inbox',
        component: () => import('@/views/inbox/index.vue'),
        meta: { title: '收集箱', icon: 'inbox', order: 7.5, requiresAdmin: true, description: '随手丢入链接或文字，AI 整理成笔记推送 Memos', navGroup: '知识', navParent: '笔记与收集', navOrder: 1 },
      },
      {
        path: 'bookmarks',
        name: 'Bookmarks',
        redirect: '/bookmarks/manage',
        meta: { title: '书签', icon: 'bookmark', order: 9, navGroup: '知识', navTitle: '书签', navOrder: 3 },
        children: [
          {
            path: 'manage',
            name: 'BookmarksManage',
            component: () => import('@/views/bookmarks/index.vue'),
            meta: { title: '书签管理', icon: 'bookmark', order: 1, requiresAdmin: true, fullScreen: true, navGroup: '知识', navParent: '书签', navOrder: 1 },
          },
          {
            path: 'public',
            name: 'BookmarksPublic',
            component: () => import('@/views/bookmarks/public.vue'),
            meta: { title: '公开书签', icon: 'bookmark', order: 2, requiresAuth: false, fullScreen: true, description: '站主公开收藏带简介的书签索引', navGroup: '知识', navParent: '书签', navOrder: 2 },
          },
        ],
      },
      {
        path: 'system',
        name: 'System',
        redirect: '/system/user-profile',
        meta: { title: '系统管理', icon: 'system', order: 99, navGroup: '系统', navTitle: '管理中心', navOrder: 1 },
        children: [
          {
            path: 'user-profile',
            name: 'SystemUserProfile',
            component: () => import('@/views/system/user-profile/index.vue'),
            meta: { title: '账号安全', icon: 'person', order: 1, navGroup: '系统', navParent: '管理中心', navOrder: 1 },
          },
          {
            // S3 首次登录强制改密页：hidden 不进侧栏菜单，仅供登录后守卫跳转
            path: 'change-password',
            name: 'SystemChangePassword',
            component: () => import('@/views/system/change-password/index.vue'),
            meta: { title: '修改密码', requiresAuth: true, hidden: true },
          },
          {
            path: 'log',
            name: 'SystemLog',
            component: () => import('@/views/system/log/index.vue'),
            meta: { title: '日志管理', icon: 'log', order: 2, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 2 },
          },
          {
            path: 'menu-visibility',
            name: 'SystemMenuVisibility',
            component: () => import('@/views/system/menu-visibility/index.vue'),
            meta: { title: '游客访问配置', icon: 'eye', order: 3, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 3 },
          },
          {
            path: 'profile',
            name: 'SystemProfile',
            component: () => import('@/views/system/profile/index.vue'),
            meta: { title: '个人主页', icon: 'info', order: 4, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 4 },
          },
          {
            path: 'file',
            name: 'SystemFile',
            component: () => import('@/views/system/file/index.vue'),
            meta: { title: '文件管理', icon: 'folder', order: 5, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 5 },
          },
          {
            path: 'monitor',
            name: 'SystemMonitor',
            component: () => import('@/views/system/monitor/index.vue'),
            meta: { title: '系统监控', icon: 'pulse', order: 6, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 6 },
          },
          {
            path: 'setting',
            name: 'SystemSetting',
            component: () => import('@/views/system/setting/index.vue'),
            meta: { title: '系统设置', icon: 'settings', order: 7, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 7 },
          },
          {
            path: 'scheduler',
            name: 'SystemScheduler',
            component: () => import('@/views/system/scheduler/index.vue'),
            meta: { title: '定时任务', icon: 'timer', order: 9, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 8 },
          },
          {
            path: 'users',
            name: 'SystemUsers',
            component: () => import('@/views/system/user/index.vue'),
            meta: { title: '用户管理', icon: 'personAdd', order: 8, requiresAdmin: true, navGroup: '系统', navParent: '管理中心', navOrder: 9 },
          },
        ],
      },
    ],
  },
  {
    // :token? 可选——「仅密码」访问模式使用固定入口 /bookmarks/secret（无 token）
    path: '/bookmarks/secret/:token?',
    name: 'BookmarksSecret',
    component: () => import('@/views/bookmarks/secret.vue'),
    meta: { title: '密藏', requiresAuth: false, hidden: true },
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/404.vue'),
    meta: { title: '404', requiresAuth: false },
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

const whiteList = ['/login']

router.beforeEach(async (to, _from, next) => {
  const authStore = useAuthStore()
  const tabStore = useTabStore()
  const menuStore = useMenuStore()

  if (to.meta.title) {
    document.title = `${to.meta.title} - Stellar`
  }

  if (whiteList.includes(to.path)) {
    if (authStore.isLogin) {
      next('/')
      return
    }
    next()
    return
  }

  // 已登录：确保 userInfo 已加载（供下方改密守卫判定），失效 token 在此兜底踢回登录
  if (authStore.isLogin && !authStore.userInfo) {
    try {
      await authStore.fetchUserInfo()
    } catch {
      authStore.handleUnauthorized()
      return
    }
  }

  // S3 首次登录强制改密：默认口令标记未清除前，除改密页外全站拦截（含公开页，游客态不受影响）
  if (authStore.isLogin && authStore.userInfo?.mustChangePassword === 1 && to.path !== '/system/change-password') {
    next('/system/change-password')
    return
  }

  // 首页等天然公开路由：游客放行；登录用户也记入多标签（否则 tab 栏停在旧页）
  // 公开来源有两套，互不互斥：
  // - 硬编码 `meta.requiresAuth === false` = 天然永远公开（首页/关于我/聊天/图片/TTS/数学/海螺…）
  // - 后端 sys_menu_visibility 配置的 publicKeys = 后台可动态开放的工具页
  // 两套独立判定：天然公开直接放行；配置公开在未登录分支按 publicKeys 命中放行。
  if (to.meta.requiresAuth === false) {
    if (authStore.isLogin) {
      tabStore.addTab(to)
    }
    next()
    return
  }

  // 未登录：加载游客可见菜单配置，命中公开的工具页则放行，否则跳登录
  if (!authStore.isLogin) {
    await menuStore.loadPublicConfig()
    if (menuStore.publicKeys.includes(to.path)) {
      next()
      return
    }
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }

  // 管理员路由：非管理员登录用户跳回首页（后端 @AdminOnly 接口兜底）
  if (to.meta.requiresAdmin && !authStore.isAdmin) {
    next('/home')
    return
  }

  tabStore.addTab(to)
  next()
})

export default router
