import type { Row } from './api'
import { states } from './pages'
export const labels: Record<string, string> = {
  id: 'ID',
  code: '编号',
  name: '名称',
  email: '邮箱',
  enabled: '状态',
  remark: '备注',
  created_at: '创建时间',
  deleted_at: '删除时间',
  deleted_by: '删除人',
  updated_at: '更新时间',
  kind: '类型',
  address: '地址',
  recipient: '收件人',
  carrier: '承运方',
  tracking_no: '运单号',
  shipped_at: '发货时间',
  received_at: '签收时间',
  contact: '联系人',
  phone: '联系电话',
  credit_code: '统一社会信用代码',
  capacity: '容量',
  category_id: '商品分类',
  parent_id: '上级分类',
  category: '分类',
  barcode: '条码',
  unit: '单位',
  spec: '规格型号',
  cost: '采购价',
  price: '单价',
  image: '图片 URL',
  username: '账号',
  password: '密码',
  role_id: '角色',
  role: '角色',
  roles: '授权角色',
  warehouses: '授权仓库',
  permissions: '角色权限',
  warehouse: '仓库',
  warehouse_id: '仓库',
  order_no: '单号',
  partner: '关联对象',
  total: '金额',
  quantity: '总数量',
  status: '状态',
  creator_name: '制单人',
  reviewer_name: '审核人',
  executor_name: '执行人',
  reviewed_at: '审核时间',
  completed_at: '完成时间',
  product: '商品',
  qty: '库存量',
  locked: '锁定量',
  available: '可用量',
  safety: '安全库存',
  version: '版本',
  before_qty: '变动前',
  delta: '变动量',
  after_qty: '变动后',
  locked_delta: '锁定变化',
  operator: '操作人',
  opened_at: '触发时间',
  module: '模块',
  action: '操作',
  reference_no: '业务编号',
  success: '执行结果',
  note: '处理记录',
}
export const forms: Record<string, string> = {
  product: 'code name category_id unit barcode spec cost price image enabled remark',
  category: 'code name parent_id enabled remark',
  warehouse: 'code name kind capacity contact phone address enabled remark',
  supplier: 'code name contact phone credit_code address enabled remark',
  customer: 'code name contact phone kind address enabled remark',
  users: 'username name password role_id warehouses enabled',
  roles: 'permissions',
}
export const orders = ['purchase', 'inbound', 'outbound', 'stocktake']
export const objects: Record<string, string> = {
  purchase: '采购单',
  inbound: '入库单',
  outbound: '出库单',
  stocktake: '盘点单',
  warehouse: '仓库',
  product: '商品',
  category: '分类',
  customer: '客户',
  supplier: '供应商',
  users: '用户',
  roles: '角色',
  inventory: '库存记录',
  transactions: '库存流水',
  alerts: '库存预警',
  permissions: '权限',
  logs: '操作日志',
  logins: '登录日志',
}
export const columns: Record<string, string> = {
  warehouse: 'code name kind contact phone capacity enabled',
  category: 'code name parent_id enabled updated_at',
  supplier: 'code name contact phone address enabled',
  customer: 'name kind phone email code enabled',
  product: 'code name category spec unit cost price enabled',
  users: 'username name role warehouses enabled created_at',
  roles: 'code name permissions',
  permissions: 'code name roles',
  inventory: 'code product warehouse qty available locked safety updated_at',
  transactions: 'order_no kind warehouse product before_qty delta after_qty locked_delta operator created_at',
  alerts: 'product warehouse available safety status opened_at',
  logs: 'username module action reference_no success created_at',
  logins: 'username module action success created_at',
}
for (const k of orders)
  columns[k] =
    'order_no warehouse ' +
    (k === 'stocktake' ? '' : 'partner ') +
    'quantity ' +
    (k === 'stocktake' ? '' : 'total ') +
    'status created_at'
export const partnerLabels: Record<string, string> = {
  purchase: '供应商',
  inbound: '关联采购单',
  outbound: '客户',
}
export function label(key: string, k: string) {
  if (key === 'customer' && k === 'name') return '客户名称'
  if (k === 'partner') return partnerLabels[key]
  if (key === 'product' && k === 'price') return '销售价'
  if (k === 'code' && ['inventory', 'product'].includes(key)) return 'SKU'
  return labels[k] || k
}
export const ids = (s: string) => (s ? String(s).split(',').map(Number) : [])
export const money = (v: number) =>
  '¥' + Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
export const statuses = (key: string) => {
  if (orders.includes(key)) return Object.keys(states).slice(0, 6)
  if (key === 'alerts') return ['OPEN', 'HANDLED', 'RESOLVED']
  if (key === 'transactions') return ['inbound', 'outbound', 'stocktake', 'lock', 'unlock']
  return []
}
export function display(k: string, v: any, refs: Record<string, Row[]> = {}) {
  if (v === null || v === undefined || v === '') return '—'
  switch (k) {
    case 'enabled':
      return v ? '启用' : '停用'
    case 'success':
      return v ? '成功' : '失败'
    case 'price':
    case 'total':
    case 'cost':
      return money(v)
    case 'warehouses':
    case 'permissions':
      return ids(v)
        .map((id) => refs[k]?.find((x) => x.id === id)?.name || id)
        .join('、')
    case 'parent_id':
      return refs.category?.find((x) => x.id === v)?.name || v
    case 'kind':
    case 'status':
      return states[v] || v
    case 'action':
      return (
        (
          {
            login: '登录',
            logout: '退出',
            changeAvatar: '修改本人头像',
            avatar: '修改客户头像',
            save: '保存资料',
            ship: '登记发货',
            order: '保存单据',
            approve: '审核通过',
            reject: '驳回',
            cancel: '取消',
            confirm: '确认执行',
            submit: '提交',
            delete: '删除',
            restore: '恢复',
            purge: '彻底删除',
            handle: '处理预警',
            safety: '安全库存',
            user: '保存用户',
            role: '角色授权',
            lock: '锁定',
            unlock: '解锁',
            upload: '批量导入',
          } as Row
        )[v] || v
      )
  }
  if (k.endsWith('_at')) return String(v).replace('T', ' ').slice(0, 19)
  return v
}
