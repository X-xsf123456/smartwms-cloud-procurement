import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { ElConfigProvider } from 'element-plus'

import 'element-plus/dist/index.css'
import './style.scss'
import App from './App.vue'
import { get, useSession } from './api'
import { pages } from './pages'
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: () => import('./Login.vue') },
    ...pages.map((p) => ({ path: p.path, component: p.component, meta: p })),
    { path: '/:any(.*)*', redirect: '/dashboard' },
  ],
})
router.beforeEach(async (to) => {
  const session = useSession()
  if (to.path === '/login') return
  if (!session.token) return '/login'
  try {
    session.user = await get('/auth/me')
  } catch {
    return '/login'
  }
  if (!session.can(to.meta.permission as string))
    return pages.find((p) => session.can(p.permission))?.path || '/login'
  document.title = to.meta.title + ' · SmartWMS'
})
const app = createApp(App)
app.config.errorHandler = (e: any) => {
  if (!e?.isAxiosError) console.error(e)
}
app.use(createPinia()).use(router).component('ElConfigProvider', ElConfigProvider).mount('#app')
