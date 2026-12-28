import 'vue-router'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    icon?: string
    order?: number
    hidden?: boolean
    affix?: boolean
    closable?: boolean
    requiresAuth?: boolean
    requiresAdmin?: boolean
    group?: string
    navGroup?: string
    navTitle?: string
    navParent?: string
    navOrder?: number
    description?: string
    fullScreen?: boolean
    fixedWorkbench?: boolean
  }
}

export interface TabItem {
  path: string
  name: string
  title: string
  icon?: string
  closable: boolean
}
