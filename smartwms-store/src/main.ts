import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import App from './App.vue'
import Catalog from './Catalog.vue'
import Cart from './Cart.vue'
import Orders from './Orders.vue'
import Account from './Account.vue'
import { useShop } from './shop'
import './style.scss'

const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/', component: Catalog },
    { path: '/favorites', component: Catalog },
    { path: '/lists', component: () => import('./Lists.vue') },
    { path: '/cart', component: Cart },
    { path: '/checkout', component: Cart, meta: { requiresBuyer: true } },
    { path: '/orders', component: Orders, meta: { requiresBuyer: true } },
    { path: '/messages', component: Orders, meta: { requiresBuyer: true } },
    { path: '/account', component: Account, meta: { requiresBuyer: true } },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})
const app = createApp(App).use(createPinia())
const shop = useShop()
router.beforeEach((to) => {
  if (!shop.token && to.meta.requiresBuyer) {
    shop.authenticate(to.fullPath)
    return router.currentRoute.value.matched.length ? false : '/'
  }
})
app.config.errorHandler = (e) => {
  if (!(e as any)?.isAxiosError) console.error(e)
}
app.use(router).mount('#app')
