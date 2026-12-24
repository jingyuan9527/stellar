import { createApp } from 'vue'
import { createPinia } from 'pinia'
import App from './App.vue'
import router from './router'
import { installGlobalFeedback } from './utils/feedback'
import { setupGlobalErrorCapture } from './utils/clientError'
import './styles/tokens.css'
import './styles/global.css'
import './styles/tailwind.css'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)

installGlobalFeedback()
setupGlobalErrorCapture(app)
// 跨标签页同步只有封面工具用到：动态加载，避免其依赖的 cover/ai stores 打进首屏入口 chunk
void import('./views/tools/cover/lib/sync').then((m) => m.setupCrossTabSync())

app.use(router)
app.mount('#app')
