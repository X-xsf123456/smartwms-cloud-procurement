import axios from 'axios'
import { defineStore } from 'pinia'
import { ElMessage, ElMessageBox } from 'element-plus'
export type Row = Record<string, any>
export type User = {
  id: number
  name: string
  username: string
  role: string
  permissions: string[]
  warehouses: number[]
}
export const useSession = defineStore('session', {
  state: () => ({ user: null as User | null, token: sessionStorage.getItem('wms') || '' }),
  actions: {
    can(p: string) {
      return !!this.user && (!p || this.user.permissions.includes(p))
    },
    clear() {
      this.user = null
      this.token = ''
      sessionStorage.removeItem('wms')
    },
    async login(username: string, password: string) {
      const data = await post('/auth/login', { username, password })
      this.token = data.token
      this.user = data.user
      sessionStorage.setItem('wms', this.token)
    },
  },
})
const api = axios.create({ baseURL: '/api/v1', timeout: 18000 })
api.interceptors.request.use((c) => {
  const token = useSession().token
  if (token) c.headers.Authorization = 'Bearer ' + token
  if (c.method === 'post')
    c.headers['Idempotency-Key'] = Array.from(crypto.getRandomValues(new Uint8Array(16)), (x) =>
      x.toString(16).padStart(2, '0'),
    ).join('')
  return c
})
api.interceptors.response.use(
  (r) => r.data.data,
  (e) => {
    ElMessage.error(e.response?.data?.message || '网络异常，请检查服务状态')
    if (e.response?.status === 401 && location.pathname !== '/login') {
      useSession().clear()
      location.replace('/login')
    }
    return Promise.reject(e)
  },
)
export const get = (path: string, params?: Row): Promise<any> => api.get(path, { params })
export const post = (path: string, data?: unknown): Promise<any> => api.post(path, data)
export async function confirmAction(message: string) {
  return ElMessageBox.confirm(message, '确认操作', {
    type: 'warning',
    confirmButtonText: '确认',
    cancelButtonText: '取消',
  }).then(
    () => true,
    () => false,
  )
}
export async function options(key: string) {
  if (key === 'customer') return get('/customer/options') as Promise<Row[]>
  const rows: Row[] = []
  for (let page = 1; ; page++) {
    const r = await get('/' + key, { page, size: 500 })
    rows.push(...r.rows)
    if (!r.rows.length || rows.length >= r.total) return rows
  }
}
