<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import {
  Archive,
  ArrowRight,
  Check,
  ChevronDown,
  ClipboardPaste,
  Download,
  ListChecks,
  Minus,
  Plus,
  RefreshCw,
  Save,
  ShoppingCart,
  Trash2,
  X,
} from 'lucide-vue-next'
import { money, useShop, type Product } from './shop'
import { exportList, listLine, parseLines, type SavedList, type ListLine } from './lists'
import Modal from './Modal.vue'
import Photo from './Photo.vue'
import ListPicker from './ListPicker.vue'

const shop = useShop(),
  route = useRoute(),
  router = useRouter()
const saved = ref<SavedList[]>([])
const source = ref<SavedList>()
const name = ref('')
const items = ref<ListLine[]>([])
const loading = ref(false),
  failed = ref(false),
  pasting = ref(false),
  input = ref('')
const pending = computed(() => shop.busy || loading.value)
const included = computed(() => new Set(items.value.map((x) => x.product_id)))
const products = computed(() => new Map(shop.products.map((x) => [x.id, x])))
const preview = computed(() => parseLines(input.value, shop.products, items.value))
const dirty = computed(() =>
  source.value
    ? name.value.trim() !== source.value.name ||
      JSON.stringify(items.value) !== JSON.stringify(source.value.items)
    : !!(items.value.length || name.value.trim()),
)
const rows = computed(() =>
  items.value.map((line, index) => {
    const p = products.value.get(line.product_id)
    const existing = shop.amount(line.product_id)
    const missing = Math.max(0, line.qty - existing)
    const issue = !p ? '已下架' : p.available < line.qty ? '可购 ' + p.available + ' ' + p.unit : ''
    const cents = p ? Math.round(p.price * 100) : 0
    return { line, index, p, existing, missing, issue, cents }
  }),
)
const eligible = computed(() => rows.value.filter((r) => r.missing > 0 && !r.issue))
const blocked = computed(() => rows.value.filter((r) => r.issue).length)
const total = computed(() => rows.value.reduce((n, r) => n + r.cents * r.line.qty, 0) / 100)
const difference = computed(() => eligible.value.reduce((n, r) => n + r.cents * r.missing, 0) / 100)
const removed = computed(() => rows.value.some((r) => !r.p))
function consent() {
  return !dirty.value || confirm('清单还有未保存的修改，确定放弃这些修改？')
}
onBeforeRouteLeave(() => (pending.value ? false : consent()))
function choose(list?: SavedList) {
  source.value = list
  name.value = list?.name || ''
  items.value = list?.items.map((x) => ({ ...x })) || []
}
function switchList(event: Event) {
  const field = event.target as HTMLSelectElement
  if (consent()) choose(saved.value.find((x) => x.id === Number(field.value)))
  field.value = String(source.value?.id || '')
}
function add(p: Product) {
  if (items.value.length >= 100) return shop.notify('每份清单最多 100 款商品', true)
  if (!included.value.has(p.id)) items.value.push(listLine(p, 1))
}
function setQty(line: ListLine, event: Event) {
  const field = event.target as HTMLInputElement
  const qty = Number(field.value)
  if (Number.isInteger(qty) && qty >= 1 && qty <= 9999) line.qty = qty
  else shop.notify('请输入 1 到 9999 的整数', true)
  field.value = String(line.qty)
}
function paste() {
  if (!preview.value.count || preview.value.errors.length) return
  items.value = preview.value.lines
  shop.notify('已合并 ' + preview.value.count + ' 款商品')
  input.value = ''
  pasting.value = false
}
async function getLists() {
  saved.value = shop.token ? await shop.call<SavedList[]>('/lists') : []
}
async function load(initial = false) {
  loading.value = true
  failed.value = false
  try {
    const orderId = Number(route.query.order)
    await Promise.all([
      shop.catalog(),
      getLists(),
      shop.token && shop.refreshPicks(),
      initial && orderId && shop.token && shop.history(),
    ])
    if (initial && (route.query.from === 'cart' || orderId)) {
      const order = shop.orders.find((o) => o.id === orderId)
      const lines = orderId ? order?.items : shop.cart
      if (lines?.length && lines.length <= 100) {
        items.value = lines.map(({ product_id, qty, name, unit, price, code }) => ({
          product_id,
          qty,
          name,
          unit,
          price,
          code,
        }))
        shop.notify('已带入商品，请命名并保存清单')
      } else shop.notify(lines?.length ? '清单最多支持 100 款商品' : '没有可带入的商品', true)
      await router.replace('/lists')
    } else choose(saved.value.find((x) => x.id === source.value?.id) || saved.value[0])
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
}
onMounted(() => load(true))
let saveAfterLogin = false
watch([() => shop.showAuth, () => shop.busy], ([open, busy]) => {
  if (!saveAfterLogin || open || busy) return
  saveAfterLogin = false
  if (shop.buyer && dirty.value && items.value.length) void save()
})
watch(
  () => shop.buyer?.id,
  (id, old) => {
    if (old) {
      saved.value = []
      choose()
      pasting.value = false
      input.value = ''
    }
    if (id && !saveAfterLogin)
      getLists()
        .then(() => {
          if (!dirty.value && saved.value.length) choose(saved.value[0])
        })
        .catch(() => {
          if (!dirty.value) failed.value = true
        })
  },
)
async function save() {
  if (!shop.buyer) {
    saveAfterLogin = true
    shop.authenticate()
    return
  }
  await shop.execute(async () => {
    try {
      const id = await shop.call<number>('/lists', {
        id: source.value?.id,
        revision: source.value?.revision,
        name: name.value.trim(),
        items: items.value.map((x) => ({ productId: x.product_id, qty: x.qty })),
      })
      try {
        await getLists()
        choose(saved.value.find((x) => x.id === id))
        shop.notify('采购清单已保存')
      } catch {
        if (shop.token) shop.notify('清单已保存，请刷新后查看最新版本', true)
      }
    } catch (e: any) {
      if (e.response?.status === 409) await shop.catalog()
    }
  })
}
async function remove() {
  const list = source.value
  if (!list || !confirm('确定删除「' + list.name + '」？已加入购物车的商品和历史订单会保留。')) return
  await shop.execute(async () => {
    await shop.call('/lists/' + list.id + '/remove', { revision: list.revision })
    saved.value = saved.value.filter((x) => x.id !== list.id)
    choose(saved.value[0])
    shop.notify('已删除清单')
  })
}
async function fill() {
  const targets = eligible.value.map((r) => ({
    productId: r.line.product_id,
    qty: r.line.qty,
    price: r.p!.price,
  }))
  if (!targets.length) return
  if (
    blocked.value &&
    !confirm(
      '有 ' +
        blocked.value +
        ' 款商品库存不足或已下架，将跳过这些商品。确定补齐其余 ' +
        targets.length +
        ' 款？',
    )
  )
    return
  await shop.execute(async () => {
    try {
      if (!shop.token) {
        await shop.catalog()
        if (
          targets.some((t) => {
            const p = products.value.get(t.productId)
            return !p || p.available < t.qty || p.price !== t.price
          })
        )
          return shop.notify('商品价格或库存已变化，请核对后再补齐', true)
      }
      await shop.fillCart(targets)
      shop.notify('已按清单补齐购物车')
    } catch (e: any) {
      if (e.response?.status === 409) await shop.catalog()
      if (!e.isAxiosError) shop.notify('无法保存本机购物车，请登录后重试', true)
    }
  })
}
function goPicker() {
  document.getElementById('list-picker')?.scrollIntoView({ behavior: 'smooth' })
}
</script>
<template>
  <div class="procure">
    <div class="row pagehead">
      <h2>采购清单</h2>
      <div class="ops">
        <button
          class="icon"
          title="刷新清单和库存"
          aria-label="刷新清单和库存"
          :disabled="pending"
          @click="consent() && load()"
        >
          <RefreshCw />
        </button>
        <button class="primary" :disabled="pending" @click="consent() && choose()">
          <Plus :size="18" />新建清单
        </button>
      </div>
    </div>
    <section v-if="failed" class="panel empty">
      清单同步失败，请检查网络后重试<button class="outline" @click="load(true)">重新加载</button>
    </section>
    <div v-else-if="loading" class="panel empty">正在同步清单和库存…</div>
    <div v-else class="workspace">
      <section class="panel sheet">
        <div class="sheet-head">
          <div class="row">
            <div v-if="saved.length" class="switch">
              <Archive :size="16" />
              <select
                aria-label="切换采购清单"
                :value="source?.id || ''"
                @change="switchList"
                :disabled="pending"
              >
                <option value="">新清单</option>
                <option v-for="entry in saved" :key="entry.id" :value="entry.id">
                  {{ entry.name }} · {{ entry.items.length }} 款
                </option>
              </select>
              <ChevronDown :size="15" />
            </div>
            <h3 v-else><ListChecks />{{ shop.buyer ? '我的清单' : '临时清单' }}</h3>
            <div class="ops">
              <button v-if="items.length" class="text" @click="exportList(name.trim(), items, products)">
                <Download :size="16" />导出 CSV
              </button>
              <button
                v-if="source"
                class="icon danger"
                title="删除清单"
                aria-label="删除清单"
                :disabled="pending"
                @click="remove"
              >
                <Trash2 />
              </button>
            </div>
          </div>
          <div class="name-row">
            <input
              v-model="name"
              maxlength="40"
              aria-label="清单名称"
              placeholder="清单名称，例如每月办公补货"
              :disabled="pending"
            />
            <button
              class="outline"
              :disabled="pending || !name.trim() || !items.length || !dirty || removed"
              @click="save"
            >
              <Save :size="16" />{{ shop.buyer ? (source && !dirty ? '已保存' : '保存清单') : '登录后保存' }}
            </button>
          </div>
        </div>
        <div class="row sheet-tools">
          <b
            >商品明细 <small>{{ items.length }} 款</small></b
          >
          <div class="ops">
            <button class="text mobile-add" @click="goPicker"><Plus :size="16" />选商品</button>
            <button class="text" :disabled="pending" @click="pasting = true">
              <ClipboardPaste :size="16" />批量粘贴
            </button>
          </div>
        </div>
        <div v-if="!items.length" class="start">
          <div class="paper"><ListChecks :size="39" /></div>
          <h3>把常买的商品放在一起</h3>
          <p>从商品库选择，或从 Excel 粘贴 SKU 和数量。<br />下次采购时，一键补齐购物车里的差额。</p>
          <div class="ops">
            <button class="outline" @click="pasting = true"><ClipboardPaste :size="16" />从表格粘贴</button>
            <router-link class="text" to="/cart" v-if="shop.count"
              >查看购物车 <ArrowRight :size="15"
            /></router-link>
          </div>
        </div>
        <div
          v-for="{ line, index, p, issue, existing, missing, cents } in rows"
          :key="line.product_id"
          class="entry"
        >
          <Photo :item="p || line" />
          <div class="description">
            <b>{{ p?.name || line.name }}</b>
            <small
              >{{ p?.code || line.code }} · ¥{{ money(p?.price ?? line.price) }} /
              {{ p?.unit || line.unit }}</small
            >
            <small v-if="p && p.price !== line.price" class="delta">上次 ¥{{ money(line.price) }}</small>
          </div>
          <div class="step">
            <button aria-label="减少数量" :disabled="line.qty <= 1 || pending" @click="line.qty--">
              <Minus />
            </button>
            <input
              aria-label="目标数量"
              inputmode="numeric"
              :value="line.qty"
              :disabled="pending"
              @change="setQty(line, $event)"
            />
            <button aria-label="增加数量" :disabled="line.qty >= 9999 || pending" @click="line.qty++">
              <Plus />
            </button>
          </div>
          <div class="subtotal">
            <b>{{ p ? '¥' + money((cents * line.qty) / 100) : '—' }}</b>
            <small :class="{ danger: issue }">
              {{ issue || (missing ? '购物车 ' + existing + ' · 待补 ' + missing : '已备齐') }}
            </small>
          </div>
          <button
            class="icon drop"
            :disabled="pending"
            :aria-label="'移除' + line.name"
            @click="items.splice(index, 1)"
          >
            <X />
          </button>
        </div>
        <div class="summary">
          <div>
            <div class="sum-label">
              清单预估 <strong>¥{{ money(total) }}</strong>
            </div>
            <p v-if="blocked" class="danger">
              {{ blocked }} 款库存不足或已下架，将跳过补货{{
                removed ? '。下架商品不计价，请移除后保存' : ''
              }}
            </p>
            <p v-else-if="!items.length">按当前售价估算，加入购物车后再结算</p>
            <p v-else-if="eligible.length">
              还需补 {{ eligible.length }} 款，预计增加 ¥{{ money(difference) }}
            </p>
            <p v-else><Check :size="15" />购物车已满足清单数量</p>
          </div>
          <button
            v-if="eligible.length || !shop.count"
            class="primary fill"
            :disabled="pending || !eligible.length"
            @click="fill"
          >
            <ShoppingCart :size="17" />{{ blocked ? '补齐可购商品' : '补齐到购物车' }}
          </button>
          <router-link v-else class="primary fill" to="/cart"
            >查看购物车<ArrowRight :size="16"
          /></router-link>
        </div>
      </section>
      <ListPicker :included="included" :pending="pending" @add="add" />
    </div>
    <Modal v-if="pasting" title="批量粘贴商品" @close="pasting = false">
      <div class="stack paste">
        <p>从 Excel 复制 SKU 和数量两列，每行一款。支持制表符、空格或逗号分隔，重复 SKU 会累加数量。</p>
        <textarea
          autofocus
          v-model="input"
          aria-label="粘贴 SKU 和数量"
          maxlength="16000"
          rows="6"
          :placeholder="
            shop.products
              .slice(0, 2)
              .map((p, i) => p.code + '    ' + (i + 1))
              .join('\n')
          "
        />
        <div class="errors" v-if="preview.errors.length" role="alert">
          <p v-for="msg in preview.errors" :key="msg">{{ msg }}</p>
        </div>
        <b v-else>已识别 {{ preview.count }} 款，新增 {{ preview.units }} 件</b>
        <button class="primary" :disabled="!preview.count || !!preview.errors.length" @click="paste">
          合并到清单
        </button>
      </div>
    </Modal>
  </div>
</template>
<style scoped lang="scss" src="./lists.scss"></style>
