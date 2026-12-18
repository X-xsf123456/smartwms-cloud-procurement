<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  Heart,
  ShoppingCart,
  PackageSearch,
  ChevronDown,
  Boxes,
  Warehouse,
  Brush,
  Coffee,
  Monitor,
  Printer,
  Package,
  ShieldCheck,
  Truck,
  RefreshCw,
  Plus,
  Minus,
  Layers3,
} from 'lucide-vue-next'
import { money, useShop, type Product } from './shop'
import Modal from './Modal.vue'
import Photo from './Photo.vue'
const route = useRoute(),
  shop = useShop()
const favorites = route.path === '/favorites'
const group = ref(''),
  sort = ref(''),
  inStock = ref(false),
  selected = ref<Product>(),
  qty = ref(1)
const groups = computed(() => ['', ...new Set(shop.products.map((p) => p.category))])
const icons: Record<string, any> = {
  '': Boxes,
  数码配件: Monitor,
  办公耗材: Printer,
  包装材料: Package,
  仓储用品: Warehouse,
  清洁用品: Brush,
  茶水用品: Coffee,
}
watch(
  () => route.query.q,
  () => {
    group.value = ''
    inStock.value = false
  },
)
const list = computed(() => {
  const keyword = String(route.query.q || '')
    .trim()
    .toLowerCase()
  const products = shop.products.filter(
    (p) =>
      (!favorites || shop.favorite(p.id)) &&
      (!inStock.value || p.available > 0) &&
      (!group.value || p.category === group.value) &&
      [p.name, p.code, p.category, p.spec].join(' ').toLowerCase().includes(keyword),
  )
  if (sort.value === 'cheap') products.sort((a, b) => a.price - b.price)
  if (sort.value === 'dear') products.sort((a, b) => b.price - a.price)
  if (sort.value === 'stock') products.sort((a, b) => b.available - a.available)
  return products
})
const limit = computed(() =>
  selected.value ? Math.max(0, Math.min(9999, selected.value.available) - shop.amount(selected.value.id)) : 0,
)
async function addSelected() {
  if (selected.value) {
    await shop.add(selected.value, qty.value)
    selected.value = undefined
  }
}
function open(p: Product) {
  selected.value = p
  qty.value = 1
}
function clearFilters() {
  group.value = ''
  inStock.value = false
}
</script>
<template>
  <section v-if="!favorites && !route.query.q" class="hero">
    <div class="intro">
      <div class="eyebrow"><Layers3 :size="16" /> SMARTWMS <i /> 企业采购平台</div>
      <h1>日常所需，<span>一站备齐</span></h1>
      <p>从办公数码到仓储包装、清洁茶水，按需选购。</p>
      <div class="perks">
        <span><RefreshCw />实时库存</span><span><ShieldCheck />下单预留</span><span><Truck />物流追踪</span>
      </div>
    </div>
    <img class="scene" src="/delivery.svg" alt="配送车和待发出的包裹" />
  </section>
  <section class="catalog-title row">
    <h2>
      {{ favorites ? '我的收藏' : route.query.q ? '搜索结果' : '全部商品' }}
      <small>{{ list.length }} 款</small>
    </h2>
    <div class="filters">
      <label class="check"><input type="checkbox" v-model="inStock" />仅看有货</label>
      <div class="sort">
        <select v-model="sort" aria-label="排序方式">
          <option value="">默认排序</option>
          <option value="cheap">价格从低到高</option>
          <option value="dear">价格从高到低</option>
          <option value="stock">库存优先</option></select
        ><ChevronDown :size="15" />
      </div>
    </div>
  </section>
  <div class="groups">
    <button v-for="v in groups" :key="v" :class="{ active: v === group }" @click="group = v">
      <component :is="icons[v] || Package" :size="16" />{{ v || '全部分类' }}
    </button>
  </div>
  <div class="products">
    <article v-for="p in list" :key="p.id" class="card">
      <button class="pic" @click="open(p)" :aria-label="'查看' + p.name"><Photo :item="p" /></button>
      <button
        class="love icon"
        :class="{ liked: shop.favorite(p.id) }"
        :aria-label="shop.favorite(p.id) ? '取消收藏' : '收藏商品'"
        :disabled="shop.busy"
        @click="shop.toggle(p)"
      >
        <Heart :fill="shop.favorite(p.id) ? 'currentColor' : 'none'" />
      </button>
      <div class="cardBody">
        <button class="pname" @click="open(p)">{{ p.name }}</button>
        <div class="meta">
          <span>{{ p.code }}</span><span class="stock" :class="{ zero: !p.available }">{{
            p.available ? '有货' : '暂时缺货'
          }}</span>
        </div>
        <div class="row priceRow">
          <div class="price">
            <small>¥</small>{{ money(p.price) }}<span>/ {{ p.unit }}</span>
          </div>
          <button
            class="add"
            title="加入购物车"
            aria-label="加入购物车"
            :disabled="shop.busy || !p.available || shop.amount(p.id) >= p.available"
            @click="shop.add(p)"
          >
            <ShoppingCart :size="18" /><em v-if="shop.amount(p.id)">{{ shop.amount(p.id) }}</em>
          </button>
        </div>
      </div>
    </article>
  </div>
  <div v-if="!list.length" class="empty panel">
    <PackageSearch :size="42" />{{
      favorites && !shop.selection.some((x) => x.favorite)
        ? '还没有收藏商品，点击商品上的爱心即可收藏'
        : '暂无符合条件的商品'
    }}<router-link to="/" class="outline" @click="clearFilters">浏览全部商品</router-link>
  </div>
  <Modal v-if="selected" title="商品详情" @close="selected = undefined">
    <Photo class="large" :item="selected" />
    <div class="stack">
      <div class="row">
        <h2>{{ selected.name }}</h2>
        <button class="icon" :class="{ liked: shop.favorite(selected.id) }" @click="shop.toggle(selected)">
          <Heart />
        </button>
      </div>
      <p class="muted">
        {{ selected.category }} · {{ selected.code }} {{ selected.spec ? ' · ' + selected.spec : '' }}
      </p>
      <div class="price">
        ¥{{ money(selected.price) }}<span>/ {{ selected.unit }}</span>
      </div>
      <div class="row">
        <span>单仓可购 {{ selected.available }} {{ selected.unit }}</span>
        <div class="step">
          <button @click="qty--" :disabled="qty <= 1"><Minus /></button
          ><input v-model.number="qty" type="number" min="1" :max="limit" /><button
            @click="qty++"
            :disabled="qty >= limit"
          >
            <Plus />
          </button>
        </div>
      </div>
      <button
        class="primary"
        :disabled="shop.busy || qty > limit || qty < 1 || !Number.isInteger(qty)"
        @click="addSelected"
      >
        <ShoppingCart :size="18" />{{ limit ? '加入购物车' : '已达可购上限' }}
      </button>
    </div>
  </Modal>
</template>
