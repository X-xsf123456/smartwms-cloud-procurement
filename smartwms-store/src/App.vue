<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ShoppingCart,
  Bell,
  UserRound,
  Search,
  Heart,
  LayoutGrid,
  ClipboardList,
  ListChecks,
  CheckCircle2,
  AlertCircle,
  X,
} from 'lucide-vue-next'
import { useShop, type Buyer } from './shop'
import AuthDialog from './AuthDialog.vue'
import Avatar from './Avatar.vue'
const shop = useShop(),
  route = useRoute(),
  router = useRouter()
const q = ref('')
const links = [
  ['/', '商品中心', LayoutGrid],
  ['/favorites', '我的收藏', Heart],
  ['/lists', '采购清单', ListChecks],
  ['/orders', '我的订单', ClipboardList],
] as const
watch(
  () => route.query.q,
  () => (q.value = String(route.query.q || '')),
  { immediate: true },
)
function search() {
  router.push({ path: '/', query: q.value.trim() ? { q: q.value.trim() } : {} })
}
async function syncAvatar() {
  const buyer = shop.buyer
  if (!buyer || shop.busy) return
  try {
    const fresh = await shop.call<Buyer>('/me')
    if (shop.buyer === buyer) buyer.avatar = fresh.avatar ?? null
  } catch {
    /* shop.call reports failed requests and handles session expiry. */
  }
}
let timer: number
onMounted(() => {
  shop.init()
  window.addEventListener('focus', syncAvatar)
  timer = window.setInterval(() => {
    if (shop.buyer && !document.hidden && !shop.busy) {
      shop.inbox()
      if (route.path === '/orders') shop.history()
    }
  }, 30000)
})
onBeforeUnmount(() => {
  clearInterval(timer)
  window.removeEventListener('focus', syncAvatar)
})
function clearSearch() {
  q.value = ''
  search()
}
</script>
<template>
  <header>
    <div class="wrap top">
      <router-link class="brand" to="/"><img src="/mark.svg" width="34" alt="" />云仓优选</router-link>
      <nav>
        <router-link v-for="[path, title, icon] in links" :key="path" :to="path"
          ><component :is="icon" :size="18" />{{ title }}</router-link
        >
      </nav>
      <form class="search" @submit.prevent="search">
        <Search :size="18" /><input
          v-model="q"
          placeholder="搜索商品名称、SKU"
          aria-label="搜索商品"
          @input="search"
        /><button type="button" v-if="q" @click="clearSearch" aria-label="清除">
          <X :size="15" />
        </button>
      </form>
      <div class="tools">
        <router-link class="icon" to="/messages" aria-label="消息中心" title="消息中心"
          ><Bell /><em v-if="shop.unread">{{ shop.unread }}</em></router-link
        >
        <router-link class="icon" to="/cart" aria-label="购物车" title="购物车"
          ><ShoppingCart /><em v-if="shop.count">{{ shop.count }}</em></router-link
        >
        <span class="sep"></span>
        <router-link v-if="shop.buyer" to="/account" class="identity" aria-label="个人中心" title="个人中心">
          <Avatar :name="shop.buyer.name" :avatar="shop.buyer.avatar" />
          <span>{{ shop.buyer.name }}</span>
        </router-link>
        <button v-else class="primary access" @click="shop.authenticate()">
          <UserRound :size="17" />登录 / 注册
        </button>
      </div>
    </div>
  </header>
  <main class="wrap">
    <div v-if="shop.failure" class="empty panel">
      商品加载失败<button class="outline" @click="shop.init">重新加载</button>
    </div>
    <div v-else-if="shop.loading" class="empty">正在加载…</div>
    <router-view v-else :key="route.path" />
  </main>
  <footer class="wrap"><span>云仓优选</span> SmartWMS · 企业采购服务</footer>
  <AuthDialog v-if="shop.showAuth" />
  <Transition
    ><div v-if="shop.toast && !shop.showAuth" class="toast" :class="{ bad: shop.error }" role="status">
      <AlertCircle v-if="shop.error" /><CheckCircle2 v-else />{{ shop.toast }}
    </div></Transition
  >
</template>
