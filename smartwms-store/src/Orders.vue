<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ClipboardList, Bell, RefreshCw, CheckCheck, Truck, ChevronRight } from 'lucide-vue-next'
import { useShop, money, time, type Order } from './shop'
import Modal from './Modal.vue'
import Photo from './Photo.vue'
const shop = useShop(),
  route = useRoute(),
  router = useRouter(),
  inbox = route.path === '/messages'
const filter = ref(''),
  loading = ref(true)
const states: Record<string, string> = {
  PENDING: '待审核',
  APPROVED: '备货中',
  COMPLETED: '已出库',
  CANCELLED: '已取消',
  REJECTED: '未通过',
}
const status = (o: Order) => (o.received_at ? '已签收' : o.shipped_at ? '已发货' : states[o.status])
const shown = computed(() => shop.orders.filter((o) => !filter.value || filter.value === status(o)))
const detail = computed(() => shop.orders.find((o) => o.order_no === route.query.no))
function open(no: string) {
  router.push({ path: '/orders', query: { no } })
}
function close() {
  router.replace('/orders')
}
async function refresh() {
  loading.value = true
  try {
    await Promise.all([shop.history(), shop.inbox()])
  } finally {
    loading.value = false
  }
}
onMounted(refresh)
async function read() {
  await shop.call('/messages/read', {})
  await shop.inbox()
}
async function perform(o: Order, action: string) {
  const msg = action === 'cancel' ? '确定取消订单并释放库存？' : '请在实际收到货物后确认签收。确定继续？'
  if (!confirm(msg)) return
  await shop.execute(async () => {
    await shop.call('/orders/' + o.id + '/' + action, {})
    await Promise.all([refresh(), shop.catalog()])
    shop.notify(action === 'cancel' ? '订单已取消' : '已确认收货')
  })
}
async function reorder(order: Order) {
  await shop.execute(async () => {
    await shop.catalog()
    let added = 0
    for (const line of order.items) {
      const p = shop.products.find((p) => p.id === line.product_id)
      const qty = shop.amount(line.product_id) + line.qty
      if (!p || qty > Math.min(p.available, 9999)) continue
      await shop.change(p.id, qty)
      added++
    }
    shop.notify(
      added === order.items.length
        ? '已按最新售价加入购物车'
        : '已加入 ' + added + ' 款，缺货或下架商品已跳过',
      !added,
    )
    if (added) router.push('/cart')
  })
}
</script>
<template>
  <div class="narrow stack" v-if="shop.buyer">
    <div class="row">
      <h2>{{ inbox ? '消息中心' : '我的订单' }}</h2>
      <button v-if="inbox && shop.unread" class="text" @click="read">
        <CheckCheck :size="17" />全部已读
      </button>
      <button v-else class="text" @click="refresh" :disabled="loading"><RefreshCw :size="16" />刷新</button>
    </div>
    <template v-if="inbox">
      <button v-for="m in shop.messages" class="panel notice" :key="m.id" @click="open(m.order_no)">
        <Bell :class="{ new: !m.seen }" />
        <div class="grow">
          <b>{{ m.message }}</b>
          <p class="muted">{{ m.order_no }} · {{ time(m.created_at) }}</p>
        </div>
        <ChevronRight />
      </button>
    </template>
    <template v-else>
      <div class="groups">
        <button
          v-for="s in ['', '待审核', '备货中', '已出库', '已发货', '已签收', '已取消', '未通过']"
          :key="s"
          :class="{ active: filter === s }"
          @click="filter = s"
        >
          {{ s || '全部' }}
        </button>
      </div>
      <article v-for="o in shown" :key="o.id" class="panel order">
        <div class="row">
          <b>{{ o.order_no }}</b><small>{{ time(o.created_at) }}</small
          ><span class="chip">{{ status(o) }}</span>
        </div>
        <div v-for="x in o.items" :key="x.product_id" class="cartline">
          <Photo :item="x" />
          <div class="grow">
            <b>{{ x.name }}</b>
            <p class="muted">¥{{ money(x.price) }} × {{ x.qty }}</p>
          </div>
          <b>¥{{ money(x.price * x.qty) }}</b>
        </div>
        <div class="row controls">
          <b class="grow">合计 ¥{{ money(o.total) }}</b>
          <button v-if="o.status === 'PENDING'" class="muted" @click="perform(o, 'cancel')">取消订单</button>
          <button v-if="o.shipped_at && !o.received_at" class="primary" @click="perform(o, 'receive')">
            确认收货
          </button>
          <router-link class="text" :to="{ path: '/lists', query: { order: o.id } }"
            >转为采购清单</router-link
          >
          <button class="outline" @click="reorder(o)" :disabled="shop.busy">再买一次</button
          ><button class="outline" @click="open(o.order_no)">订单详情</button>
        </div>
      </article>
    </template>
    <div class="empty panel" v-if="!loading && !(inbox ? shop.messages.length : shown.length)">
      <ClipboardList :size="42" />{{ inbox ? '暂无消息' : '暂无相关订单'
      }}<router-link class="text" to="/">去选购</router-link>
    </div>
  </div>
  <Modal v-if="detail" title="订单详情" @close="close">
    <div class="stack">
      <div class="row">
        <b>{{ detail.order_no }}</b><span class="chip">{{ status(detail) }}</span>
      </div>
      <p class="muted">{{ detail.recipient }} · {{ detail.phone }}<br />{{ detail.address }}</p>
      <p class="track" v-if="detail.status === 'PENDING'">
        待审核预留至 {{ time(detail.expires_at) }}，超时自动取消。
      </p>
      <p v-if="detail.remark">备注：{{ detail.remark }}</p>
      <div v-for="item in detail.items" :key="item.product_id" class="row">
        <span>{{ item.name }} × {{ item.qty }}</span
        ><b>¥{{ money(item.price * item.qty) }}</b>
      </div>
      <div class="row">
        <b>商品合计</b><b class="price">¥{{ money(detail.total) }}</b>
      </div>
      <h3><Truck />配送进度 · {{ detail.warehouse }}</h3>
      <p v-if="detail.tracking_no" class="track">{{ detail.carrier }}　{{ detail.tracking_no }}</p>
      <div class="timeline">
        <div v-for="m in shop.messages.filter((x) => x.order_id === detail!.id)" :key="m.id">
          {{ m.message }} <small>{{ time(m.created_at) }}</small>
        </div>
      </div>
      <button v-if="detail.status === 'PENDING'" class="outline" @click="perform(detail, 'cancel')">
        取消订单
      </button>
      <button
        v-if="detail.shipped_at && !detail.received_at"
        class="primary"
        @click="perform(detail, 'receive')"
      >
        确认收货
      </button>
    </div>
  </Modal>
</template>
