<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ShoppingCart, ListPlus, Trash2, Plus, Minus, ArrowRight } from 'lucide-vue-next'
import { money, useShop, type Line } from './shop'
import Photo from './Photo.vue'
import AddressBook from './AddressBook.vue'
const shop = useShop(),
  router = useRouter(),
  checkout = useRoute().path === '/checkout'
const addressId = ref(shop.addresses[0]?.id),
  note = ref('')
const invalid = computed(() => shop.cart.some((x) => x.qty > x.available))
const syncing = ref(false),
  syncFailed = ref(false)
async function sync() {
  syncing.value = true
  syncFailed.value = false
  try {
    const jobs = [shop.catalog()]
    if (shop.token) jobs.push(shop.refreshPicks())
    if (checkout && shop.token) jobs.push(shop.refreshAddresses())
    const results = await Promise.allSettled(jobs)
    syncFailed.value = results.some((r) => r.status === 'rejected')
    if (checkout && !shop.addresses.some((a) => a.id === addressId.value))
      addressId.value = shop.addresses[0]?.id
  } finally {
    syncing.value = false
  }
}
onMounted(sync)
function update(line: Line, value: number) {
  if (syncing.value || shop.busy) return
  if (value === 0 && !confirm('从购物车移除该商品？')) return
  if (value > line.available) return shop.notify('超过当前可购数量', true)
  shop.execute(() => shop.change(line.id, value))
}
function edit(line: Line, e: Event) {
  const field = e.target as HTMLInputElement
  const n = Number(field.value)
  field.value = String(line.qty)
  if (!Number.isInteger(n) || n <= 0) return shop.notify('请输入正整数', true)
  update(line, n)
}
let requestId = ''
async function submit() {
  if (!checkout) return router.push('/checkout')
  const selected = shop.addresses.find((a) => a.id === addressId.value)
  if (!selected) return shop.notify('请选择收货地址', true)
  const { recipient, phone, address } = selected
  if (!confirm('确认提交订单并预留库存？货款线下结算。')) return
  await shop.execute(async () => {
    const items = shop.cart.map((x) => ({ productId: x.id, price: x.price, qty: x.qty }))
    requestId ||= crypto.randomUUID()
    let no: string
    try {
      no = await shop.call<string>('/orders', {
        items,
        addressId: selected.id,
        destination: { recipient, phone, address },
        requestId,
        note: note.value,
      })
    } catch (e: any) {
      if ([400, 404, 409].includes(e.response?.status)) requestId = ''
      if (shop.token) await sync()
      return
    }
    // The order is committed. A later refresh failure must never offer to resubmit it.
    shop.clearPurchased(items.map((x) => x.productId))
    shop.notify('订单已提交，等待仓库审核')
    await router.replace({ path: '/orders', query: { no } })
    if (shop.token) {
      const refreshed = await Promise.allSettled([shop.refreshPicks(), shop.catalog()])
      if (shop.token && refreshed.some((r) => r.status === 'rejected'))
        shop.notify('订单已提交，购物车数据暂未同步，请稍后刷新', true)
    }
  })
}
</script>
<template>
  <div class="pagehead row">
    <h2>
      {{ checkout ? '确认订单' : '购物车' }} <small>{{ shop.cart.length }} 款</small>
    </h2>
    <router-link class="text" :to="checkout ? '/cart' : '/'"
      >{{ checkout ? '返回购物车' : '继续选购' }} <ArrowRight :size="16"
    /></router-link>
  </div>
  <div v-if="syncFailed" class="panel empty">
    购物车同步失败<button class="outline" @click="sync">重新加载</button>
  </div>
  <div v-else-if="syncing && !shop.cart.length" class="panel empty">正在同步购物车…</div>
  <div v-else-if="!shop.cart.length" class="panel empty">
    <ShoppingCart :size="40" />购物车还是空的<router-link class="primary" to="/">去选购</router-link>
  </div>
  <div v-else class="split">
    <div class="stack">
      <AddressBook v-if="checkout && shop.buyer" v-model="addressId" choose />
      <section class="panel">
        <h3>商品清单</h3>
        <div v-for="line in shop.cart" :key="line.id" class="cartline" :class="{ compact: checkout }">
          <Photo :item="line" />
          <div class="grow">
            <b>{{ line.name }}</b>
            <p class="muted">¥{{ money(line.price) }} / {{ line.unit }}</p>
            <small v-if="line.qty > line.available" class="danger"
              >库存不足，可购 {{ line.available }} {{ line.unit }}</small
            >
          </div>
          <span v-if="checkout">× {{ line.qty }}</span>
          <div v-else class="step">
            <button
              @click="update(line, Math.min(line.available, line.qty - 1))"
              :disabled="line.qty === 1 || !line.available || shop.busy || syncing"
            >
              <Minus /></button
            ><input
              :value="line.qty"
              inputmode="numeric"
              :disabled="shop.busy || syncing"
              aria-label="数量"
              @change="edit(line, $event)"
            /><button
              @click="update(line, line.qty + 1)"
              :disabled="line.qty >= Math.min(line.available, 9999) || shop.busy || syncing"
            >
              <Plus />
            </button>
          </div>
          <b>¥{{ money(line.qty * line.price) }}</b>
          <button
            class="icon"
            v-if="!checkout"
            @click="update(line, 0)"
            :disabled="shop.busy || syncing"
            title="移除"
          >
            <Trash2 :size="17" />
          </button>
        </div>
        <label v-if="checkout"
          >订单备注<textarea v-model="note" maxlength="240" placeholder="如有配送要求，请在此填写（选填）" />
        </label>
      </section>
    </div>
    <aside class="panel stack">
      <h3>结算明细</h3>
      <div class="row"><span class="muted">商品数量</span>{{ shop.count }} 件</div>
      <div class="row"><span class="muted">结算方式</span>线下结算</div>
      <div class="row sum">
        <b>商品合计</b><strong class="price">¥{{ money(shop.total) }}</strong>
      </div>
      <p class="muted">
        提交时自动匹配能配齐整单的仓库。待审核期间可自行取消。<template v-if="shop.holdHours"
          >{{ shop.holdHours }} 小时内未审核，系统将自动取消订单并释放预留库存。</template
        >
      </p>
      <button
        :disabled="syncing || shop.busy || invalid || (checkout && !addressId)"
        class="primary"
        @click="submit"
      >
        {{ checkout ? '提交订单' : '去结算' }}<ArrowRight :size="17" />
      </button>
      <router-link v-if="!checkout && !syncing" class="outline" to="/lists?from=cart">
        <ListPlus :size="18" />转为采购清单
      </router-link>
      <small v-if="invalid" class="danger">请先在购物车调整缺货商品数量</small>
    </aside>
  </div>
</template>
