import { defineStore } from 'pinia'
import axios from 'axios'
import { computed, ref } from 'vue'
export type Product = {
  id: number
  name: string
  unit: string
  price: number
  code: string
  category: string
  available: number
  image?: string
  spec?: string
}
export type PickLine = {
  product_id: number
  qty: number
  favorite: boolean
  name?: string
  code?: string
  unit?: string
  image?: string
  price?: number
}
export type Line = Product & { qty: number; favorite: boolean; product_id: number }
export type Buyer = {
  name: string
  id: number
  username: string
  phone: string | null
  email: string | null
  phoneVerified: boolean
  emailVerified: boolean
  avatar: string | null
}
export type Address = { id?: number; recipient: string; phone: string; address: string; preferred: boolean }
export type Notice = {
  id: number
  order_id: number
  order_no: string
  message: string
  created_at: string
  seen: boolean
}
export type Order = Address & {
  id: number
  order_no: string
  created_at: string
  warehouse: string
  status: string
  expires_at: string
  total: number
  items: Line[]
  remark?: string
  carrier?: string
  tracking_no?: string
  shipped_at?: string
  received_at?: string
}
export const money = (n: number) =>
  Number(n).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
export const time = (d: string) => d?.replace('T', ' ').slice(0, 16)
const api = axios.create({ baseURL: '/api/v1/store', timeout: 12000 })
const guestKey = 'shop-guest'
const readGuest = (): PickLine[] => {
  try {
    const saved = JSON.parse(localStorage.getItem(guestKey) || '[]')
    if (!Array.isArray(saved)) return []
    return saved.filter(
      (x) =>
        Number.isSafeInteger(x?.product_id) &&
        x.product_id > 0 &&
        Number.isInteger(x.qty) &&
        x.qty >= 0 &&
        x.qty <= 9999 &&
        typeof x.favorite === 'boolean',
    )
  } catch {
    return []
  }
}
export const useShop = defineStore('shop', () => {
  const token = ref(sessionStorage.getItem('shop-token') || ''),
    buyer = ref<Buyer>()
  const products = ref<Product[]>([]),
    selection = ref<PickLine[]>(token.value ? [] : readGuest()),
    addresses = ref<Address[]>([])
  const messages = ref<Notice[]>([]),
    orders = ref<Order[]>([])
  const showAuth = ref(false),
    destination = ref(''),
    busy = ref(false),
    loading = ref(true),
    failure = ref(false)
  const holdHours = ref<number>()
  const toast = ref(''),
    error = ref(false)
  let timer: number
  function notify(message: string, bad = false) {
    error.value = bad
    toast.value = message
    clearTimeout(timer)
    timer = window.setTimeout(() => (toast.value = ''), 3500)
  }
  function authenticate(next = '') {
    destination.value = next
    showAuth.value = true
  }
  function clear() {
    token.value = ''
    sessionStorage.removeItem('shop-token')
    buyer.value = undefined
    addresses.value = []
    orders.value = []
    messages.value = []
    selection.value = readGuest()
  }
  async function call<T>(url: string, data?: unknown): Promise<T> {
    const session = token.value
    try {
      const r = await api({
        url,
        method: data === undefined ? 'GET' : 'POST',
        data,
        headers: session ? { Authorization: 'Bearer ' + session } : {},
      })
      if (session && session !== token.value)
        throw Object.assign(new Error('会话已变化'), { isAxiosError: true })
      return r.data.data
    } catch (e: any) {
      if (e.response?.status === 401 && session === token.value && session) {
        clear()
        authenticate(location.pathname + location.search)
      }
      if (session === token.value || !token.value)
        notify(e.response?.data?.message || '请求失败，请稍后重试', true)
      throw e
    }
  }
  const cart = computed<Line[]>(() =>
    selection.value
      .filter((x) => x.qty > 0)
      .map((x) => {
        const item = products.value.find((p) => p.id === x.product_id)
        return {
          ...x,
          ...(item || {
            id: x.product_id,
            name: x.name || '已下架商品',
            code: x.code || '',
            unit: x.unit || '件',
            price: x.price || 0,
            category: '已下架',
            available: 0,
          }),
        }
      }),
  )
  const count = computed(() => cart.value.reduce((n, i) => n + i.qty, 0))
  const total = computed(() => cart.value.reduce((n, i) => n + Math.round(i.price * 100) * i.qty, 0) / 100)
  const unread = computed(() => messages.value.filter((m) => !m.seen).length)
  const favorite = (id: number) => !!selection.value.find((x) => x.product_id === id)?.favorite
  const amount = (id: number) => selection.value.find((x) => x.product_id === id)?.qty || 0
  let catalogRequest = 0,
    picksRequest = 0
  async function catalog() {
    const seq = ++catalogRequest
    const list = await call<Product[]>('/catalog')
    if (seq === catalogRequest) products.value = list
  }
  async function refreshPicks() {
    const seq = ++picksRequest
    const picks = await call<PickLine[]>('/selection')
    if (seq === picksRequest) selection.value = picks
  }
  function clearPurchased(productIds: number[]) {
    picksRequest++
    const purchased = new Set(productIds)
    selection.value = selection.value
      .map((x) => (purchased.has(x.product_id) ? { ...x, qty: 0 } : x))
      .filter((x) => x.qty || x.favorite)
  }
  async function refreshAddresses() {
    addresses.value = await call<Address[]>('/addresses')
  }
  async function inbox() {
    if (token.value) messages.value = await call<Notice[]>('/messages')
  }
  async function history() {
    if (token.value) orders.value = await call<Order[]>('/orders')
  }
  async function session() {
    buyer.value = await call<Buyer>('/me')
    await Promise.all([
      refreshPicks(),
      refreshAddresses(),
      inbox(),
      call<number>('/policy').then((v) => (holdHours.value = v)),
    ])
  }
  async function init() {
    failure.value = false
    loading.value = true
    try {
      await catalog()
      if (token.value) await session()
    } catch {
      failure.value = !!token.value || !products.value.length
    } finally {
      loading.value = false
    }
  }
  async function change(id: number, qty?: number, liked?: boolean) {
    const current = selection.value.find((x) => x.product_id === id)
    if (qty !== undefined && (qty < 0 || qty > 9999 || !Number.isInteger(qty)))
      return notify('请输入 0 到 9999 的整数', true)
    if (token.value) await call('/selection', { productId: id, qty, favorite: liked })
    const line = {
      product_id: id,
      qty: qty ?? current?.qty ?? 0,
      favorite: liked ?? current?.favorite ?? false,
    }
    picksRequest++
    const next = selection.value.filter((x) => x.product_id !== id)
    if (line.qty || line.favorite)
      next.splice(
        Math.max(
          0,
          selection.value.findIndex((x) => x.product_id === id),
        ),
        0,
        { ...current, ...line },
      )
    selection.value = next
    if (!token.value) localStorage.setItem(guestKey, JSON.stringify(next))
  }
  async function fillCart(items: { productId: number; qty: number; price: number }[]) {
    if (token.value) {
      const picks = await call<PickLine[]>('/selection/fill', { items })
      picksRequest++
      selection.value = picks
      return
    }
    const next = new Map(selection.value.map((x) => [x.product_id, x]))
    for (const { productId, qty } of items) {
      const current = next.get(productId)
      if (!current || current.qty < qty)
        next.set(productId, { product_id: productId, qty, favorite: current?.favorite ?? false })
    }
    const picks = Array.from(next.values())
    localStorage.setItem(guestKey, JSON.stringify(picks))
    selection.value = picks
  }
  async function execute(fn: () => Promise<void>) {
    if (busy.value) return
    busy.value = true
    try {
      await fn()
    } finally {
      busy.value = false
    }
  }
  async function add(p: Product, qty = 1) {
    await execute(async () => {
      const sum = amount(p.id) + qty
      if (sum > Math.min(p.available, 9999)) return notify('购物车数量已达可购上限', true)
      await change(p.id, sum)
      notify('已加入购物车')
    })
  }
  async function toggle(p: Product) {
    await execute(async () => {
      const liked = !favorite(p.id)
      await change(p.id, undefined, liked)
      notify(liked ? '已加入收藏' : '已取消收藏')
    })
  }
  async function signin(
    mode: 'password' | 'register' | 'login',
    identifier: string,
    password: string,
    name: string,
    code: string,
    fields?: { username?: string; phone?: string; email?: string },
  ) {
    const register = mode === 'register'
    const r = await call<{ token: string }>(
      register ? '/register' : mode === 'login' ? '/code-login' : '/login',
      register
        ? { ...fields, password, name, code: code || undefined }
        : mode === 'login'
          ? { identifier, code }
          : { identifier, password },
    )
    token.value = r.token
    sessionStorage.setItem('shop-token', r.token)
    await session()
    const pending = readGuest().filter((x) => products.value.some((p) => p.id === x.product_id))
    for (const item of pending) {
      const id = item.product_id
      await change(id, Math.min(9999, amount(id) + item.qty), item.favorite || favorite(id))
      localStorage.setItem(guestKey, JSON.stringify(readGuest().filter((x) => x.product_id !== id)))
    }
    localStorage.removeItem(guestKey)
    showAuth.value = false
    notify(register ? '注册成功，欢迎来到云仓优选' : '登录成功')
  }
  async function logout() {
    await call('/logout', {})
    clear()
    notify('已安全退出')
  }
  return {
    token,
    buyer,
    holdHours,
    products,
    selection,
    addresses,
    messages,
    orders,
    showAuth,
    destination,
    busy,
    loading,
    failure,
    toast,
    error,
    cart,
    count,
    total,
    unread,
    notify,
    call,
    authenticate,
    init,
    change,
    add,
    toggle,
    amount,
    favorite,
    signin,
    logout,
    catalog,
    refreshAddresses,
    refreshPicks,
    fillCart,
    clearPurchased,
    history,
    inbox,
    execute,
  }
})
