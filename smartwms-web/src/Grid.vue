<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, reactive } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Search, Plus, Download, Upload, Trash2, ArchiveRestore, ArrowLeft } from 'lucide-vue-next'
import { ElMessage, ElMessageBox } from 'element-plus'
import Papa from 'papaparse'
import { get, post, options, confirmAction, useSession, type Row } from './api'
import { states } from './pages'
import { orders, columns, forms, label, display, statuses, objects } from './schema'
import Portrait from './Portrait.vue'
import CustomerDetail from './CustomerDetail.vue'
import { useRemoval } from './useRemoval'
import Editor from './Editor.vue'
import OrderEditor from './OrderEditor.vue'
const route = useRoute(),
  router = useRouter(),
  s = useSession()
const key = route.meta.key as string,
  isOrder = orders.includes(key),
  isLog = key === 'logs',
  isMaster = !!forms[key] && !['users', 'roles'].includes(key)
const canEdit = isOrder
  ? s.can(key === 'stocktake' ? 'stock' : 'order')
  : isMaster
    ? s.can(key === 'warehouse' ? 'system' : 'master')
    : key === 'users'
const scoped = isOrder || ['inventory', 'transactions', 'alerts'].includes(key)
const log = ref('logs'),
  rows = ref<Row[]>([]),
  total = ref(0),
  loading = ref(false),
  editing = ref<Row>(),
  details = ref<Row>(),
  refs = reactive<Record<string, Row[]>>({})
const filter = reactive<Row>({
  q: '',
  page: 1,
  size: 15,
  warehouse: route.query.warehouse ? Number(route.query.warehouse) : undefined,
  status: route.query.status,
  product: route.query.product,
  partner: route.query.partner,
})
const range = ref<string[]>(
    route.query.from && route.query.to ? [String(route.query.from), String(route.query.to)] : [],
  ),
  file = ref<HTMLInputElement>()
const canRemove = isLog
  ? s.user?.role === 'SUPER_ADMIN'
  : ['users', 'roles', 'permissions'].includes(key)
    ? s.can('system')
    : isOrder || isMaster
      ? canEdit
      : s.can('stock')
const removalKind = () => (isLog ? log.value : key)
const {
  table,
  selection,
  trash,
  working,
  blocked,
  purgeBlocked,
  purgeReason,
  selectable,
  clearSelection,
  remove,
} = useRemoval(removalKind, async () => {
  await load()
  if (key === 'category') refs.category = await options(key)
  if (key === 'permissions') s.user = await get('/auth/me')
})
function switchTrash() {
  trash.value = !trash.value
  switchList()
}
function switchList() {
  rows.value = []
  total.value = 0
  reset()
}
const recycleFields: Record<string, string> = {
  product: 'code name category price enabled',
  warehouse: 'code name kind contact enabled',
  customer: 'name phone code enabled',
  supplier: 'code name contact phone enabled',
  users: 'username name role enabled',
  transactions: 'order_no kind warehouse product delta',
  inventory: 'code product warehouse qty locked',
  logs: 'username module action reference_no success',
  logins: 'username action success created_at',
}
const cols = computed(() => {
  const kind = removalKind()
  if (!trash.value) return columns[kind].split(' ')
  const fields = isOrder
    ? 'order_no warehouse ' + (key === 'stocktake' ? '' : 'partner ') + 'quantity status'
    : recycleFields[kind] || columns[kind]
  return [...fields.split(' ').filter((k) => k !== 'updated_at'), 'deleted_by', 'deleted_at']
})
const recycleHint = computed(() => {
  if (purgeReason.value) return purgeReason.value
  if (key === 'inventory') return '只有库存量和锁定量都为零的记录才能彻底删除。恢复后可继续出入库。'
  if (key === 'transactions') return '彻底删除会移除流水明细，保留每日汇总，不会变更实际库存。'
  if (key === 'customer') return '已绑定商城账号的客户只能恢复。其他记录彻底删除后无法找回。'
  if (key === 'roles') return '彻底删除前，请先为关联用户更换角色。恢复后原有授权重新生效。'
  if (key === 'permissions') return '恢复后原有授权重新生效。彻底删除会移除所有角色对该权限的授权。'
  return '恢复后将返回原列表。彻底删除无法撤销，请核对所选记录。'
})
const filters = statuses(key)
const actionWidth = computed(() => {
  if (trash.value) return 192
  if (isOrder) return canRemove ? 238 : 145
  if (key === 'inventory') return canRemove ? 262 : 78
  if (key === 'users' || key === 'permissions' || key === 'alerts' || key === 'roles') return 166
  if (isMaster && canEdit) return 196
  return 134
})
const actions =
  canRemove ||
  isOrder ||
  canEdit ||
  ['roles', 'alerts', 'permissions', 'product'].includes(key) ||
  key === 'inventory'
const title = route.meta.title as string
const widths: Row = {
  qty: 75,
  available: 78,
  locked: 78,
  safety: 92,
  quantity: 79,
  total: 99,
  creator_name: 96,
  order_no: 190,
  reference_no: 196,
  created_at: 164,
  deleted_at: 166,
  deleted_by: 100,
  opened_at: 174,
  updated_at: 174,
  permissions: 300,
  code: 130,
  product: 129,
  warehouse: 109,
  partner: 150,
  name: key === 'customer' ? 204 : 160,
  phone: 128,
  email: 155,
  roles: 300,
  warehouses: 190,
  status: 96,
}
const shipment = ref<Row>()
const shipping = ref(false)
async function ship() {
  const info = shipment.value
  if (!info || !info.carrier.trim() || !/^[a-zA-Z0-9-]{4,64}$/.test(info.trackingNo))
    return ElMessage.warning('请填写承运方和有效的运单号')
  if (!(await confirmAction('确认已将包裹交给承运方？发货信息将立即通知客户。'))) return
  shipping.value = true
  try {
    await post('/shipments/' + info.id, { carrier: info.carrier, trackingNo: info.trackingNo })
    shipment.value = undefined
    ElMessage.success('已通知客户')
    await load()
  } finally {
    shipping.value = false
  }
}
let seq = 0
async function load(): Promise<void> {
  clearSelection()
  const id = ++seq
  loading.value = true
  try {
    const data = await get('/' + (isLog ? log.value : key), {
      ...filter,
      deleted: trash.value || undefined,
      from: range.value?.[0],
      to: range.value?.[1],
    })
    if (id === seq) {
      const last = Math.max(1, Math.ceil(data.total / filter.size))
      if (filter.page > last) {
        filter.page = last
        return load()
      }
      rows.value = data.rows
      total.value = data.total
    }
  } finally {
    if (id === seq) loading.value = false
  }
}
function search() {
  filter.page = 1
  load()
}
function reset() {
  Object.assign(filter, {
    q: '',
    warehouse: undefined,
    status: undefined,
    product: undefined,
    partner: undefined,
  })
  range.value = []
  search()
}
function refreshCustomers() {
  if (key !== 'customer' || editing.value || loading.value) return
  if (working.value || (trash.value && details.value)) return
  if (details.value) customerUpdated()
  else load()
}
onBeforeUnmount(() => window.removeEventListener('focus', refreshCustomers))
onMounted(async () => {
  if (key === 'customer') window.addEventListener('focus', refreshCustomers)
  load()
  if (scoped || key === 'users') refs.warehouses = await options('warehouse')
  if (key === 'category') refs.category = await options('category')
  if (key === 'roles') refs.permissions = await options('permissions')
  if (key === 'inbound' && route.query.purchase && canEdit)
    editing.value = { warehouse_id: Number(route.query.warehouse), purchase_id: Number(route.query.purchase) }
})
function saved() {
  const self = editing.value?.id === s.user?.id
  editing.value = undefined
  if (key === 'roles' || (key === 'users' && self)) {
    s.clear()
    router.replace('/login')
    return
  }
  if (route.query.purchase) router.replace('/inbound/list')
  else {
    search()
    if (key === 'category') options(key).then((r) => (refs.category = r))
  }
}
async function detail(row: Row) {
  const info = { ...row }
  if (key === 'customer') {
    const fresh = await get('/customer/' + row.id)
    if (!trash.value) Object.assign(row, fresh)
    details.value = fresh
    return
  }
  if (isOrder) Object.assign(info, await get('/orders/' + key + '/' + row.id))
  if (key === 'alerts') info.records = await get('/alerts/' + row.id + '/history')
  details.value = info
}
async function customerUpdated() {
  const id = details.value?.id
  if (!id) return
  const fresh = await get('/customer/' + id)
  if (details.value?.id === id) details.value = fresh
  await load()
}
async function run(path: string, msg: string, body?: Row) {
  if (!(await confirmAction(msg))) return
  await post(path, body)
  ElMessage.success('操作成功')
  load()
}
function act(row: Row, op: string, msg: string) {
  return run('/orders/' + key + '/' + row.id + '/' + op, '确认' + msg + '单据 ' + row.order_no + '？')
}
async function adjust(row: Row, op: string, msg: string) {
  const alert = op === 'handle'
  const r = await ElMessageBox.prompt(alert ? '请填写处理说明' : msg + ' · ' + row.product, msg, {
    confirmButtonText: '确认',
    cancelButtonText: '取消',
    inputValue: op === 'safety' ? String(row.safety) : '',
    inputPattern: alert ? /^(?=.*\S).{1,200}$/ : op === 'safety' ? /^\d{1,9}$/ : /^[1-9]\d{0,8}$/,
    inputErrorMessage: '请输入有效内容',
  }).catch(() => null)
  if (!r) return
  await post('/' + key + '/' + row.id + '/' + op, alert ? { note: r.value } : { qty: Number(r.value) })
  ElMessage.success('已更新')
  load()
}
async function exportFile() {
  const list = await options('product')
  const csv = Papa.unparse(
    { fields: forms.product.split(' '), data: list.map((r) => forms.product.split(' ').map((k) => r[k])) },
    { escapeFormulae: true },
  )
  const link = document.createElement('a')
  link.href = URL.createObjectURL(new Blob(['\ufeff' + csv], { type: 'text/csv;charset=utf-8' }))
  link.download = '商品目录.csv'
  link.click()
  setTimeout(() => URL.revokeObjectURL(link.href), 1000)
}
async function upload() {
  const current = file.value?.files?.[0]
  if (!current) return
  file.value!.value = ''
  if (current.size > 2000000) return ElMessage.warning('请选择小于 2 MB 的 CSV')
  const parsed = Papa.parse<Row>(await current.text(), { header: true, skipEmptyLines: 'greedy' })
  if (
    parsed.errors.length ||
    !parsed.data.length ||
    parsed.data.some((x) => !x.code || !x.name || !x.category_id || !x.unit || !x.cost || !x.price)
  )
    return ElMessage.warning('请参考导出的 CSV 表头与必填字段')
  const rows = parsed.data.map((x) => ({
    ...x,
    enabled: !['false', '0'].includes(x.enabled),
    category_id: Number(x.category_id),
  }))
  await run('/products/import', '确认导入 ' + rows.length + ' 件商品？遇到重复编号会整批回滚。', { rows })
}
const tag = (v: any) =>
  ['COMPLETED', 'RESOLVED', 'APPROVED', true, 1].includes(v)
    ? 'success'
    : ['OPEN', 'REJECTED', false, 0].includes(v)
      ? 'danger'
      : v === 'PENDING'
        ? 'warning'
        : 'info'
</script>
<template>
  <div class="heading">
    <h2>{{ title }}{{ trash ? ' · 回收站' : '' }}</h2>
    <div v-if="canRemove && selection.length" class="selected-info" aria-live="polite">
      <span
        >本页已选 <strong>{{ selection.length }}</strong> 条</span
      >
      <el-button type="primary" link :disabled="working" @click="clearSelection">清空选择</el-button>
    </div>
    <i class="push" />
    <template v-if="key === 'product' && canEdit && !trash">
      <input hidden type="file" accept=".csv" ref="file" @change="upload" />
      <el-button @click="file?.click()"><Upload :size="15" />导入 CSV</el-button
      ><el-button @click="exportFile"><Download :size="15" />导出</el-button>
    </template>
    <el-button v-if="canRemove" :disabled="loading || working" @click="switchTrash">
      <ArrowLeft v-if="trash" :size="16" /><Trash2 v-else :size="16" />{{ trash ? '返回列表' : '回收站' }}
    </el-button>
    <el-button
      v-if="canRemove"
      class="batch-action"
      :type="trash ? 'success' : 'danger'"
      plain
      :disabled="loading || working || !selection.length"
      @click="remove()"
    >
      <ArchiveRestore v-if="trash" :size="16" /><Trash2 v-else :size="16" />{{
        trash ? '批量恢复' : '批量删除'
      }}{{ selection.length ? ' (' + selection.length + ')' : '' }}
    </el-button>
    <el-button
      v-if="canRemove && trash"
      class="batch-purge"
      type="danger"
      plain
      :disabled="loading || working || !selection.length || !!purgeReason"
      :title="purgeReason"
      @click="remove(undefined, true)"
    >
      <Trash2 :size="16" />批量彻底删除{{ selection.length ? ' (' + selection.length + ')' : '' }}
    </el-button>
    <el-button v-if="canEdit && !trash" type="primary" @click="editing = {}"
      ><Plus :size="16" />{{ isOrder ? '新建' : '新增' }}{{ objects[key] }}</el-button
    >
  </div>
  <div class="panel list">
    <el-radio-group v-if="isLog" v-model="log" :disabled="loading || working" @change="switchList"
      ><el-radio-button value="logs">操作日志</el-radio-button
      ><el-radio-button value="logins">登录日志</el-radio-button></el-radio-group
    >
    <div class="toolbar">
      <el-input
        v-model="filter.q"
        :prefix-icon="Search"
        :style="key === 'customer' ? { width: 'min(310px,100%)' } : undefined"
        :placeholder="
          key === 'customer'
            ? '搜索名称、编号、账号、手机或邮箱'
            : isLog
              ? '搜索账号、模块或单号'
              : isOrder
                ? '搜索单号、仓库或制单人'
                : '搜索名称或编号'
        "
        clearable
        @keyup.enter="search"
        @clear="search"
      />
      <el-select v-if="scoped" v-model="filter.warehouse" clearable placeholder="全部仓库" @change="search"
        ><el-option v-for="w in refs.warehouses" :key="w.id" :value="w.id" :label="w.name"
      /></el-select>
      <el-select
        v-if="filters.length"
        v-model="filter.status"
        clearable
        placeholder="全部状态"
        @change="search"
        ><el-option v-for="v in filters" :key="v" :label="states[v]" :value="v"
      /></el-select>
      <el-select
        v-else-if="canEdit || isLog"
        v-model="filter.status"
        clearable
        placeholder="全部状态"
        @change="search"
        ><el-option value="1" :label="isLog ? '成功' : '启用'" /><el-option
          value="0"
          :label="isLog ? '失败' : '停用'"
      /></el-select>
      <el-date-picker
        v-if="isLog || isOrder || key === 'transactions'"
        type="daterange"
        v-model="range"
        value-format="YYYY-MM-DD"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        @change="search"
      />
      <el-button type="primary" @click="search">查询</el-button><el-button @click="reset">重置</el-button>
      <el-tag v-if="filter.partner || filter.product" closable @close="reset">关联记录</el-tag>
    </div>
    <div class="recycle-notice" v-if="trash" role="status">
      <Trash2 :size="16" />
      <span>{{ recycleHint }}</span>
    </div>
    <el-table
      ref="table"
      v-loading="loading"
      :data="rows"
      :empty-text="trash ? '回收站中暂无符合条件的记录' : '暂无符合条件的记录'"
      row-key="id"
      @selection-change="selection = $event"
    >
      <el-table-column
        v-if="canRemove"
        type="selection"
        width="45"
        align="center"
        fixed="left"
        :selectable="selectable"
      />
      <el-table-column
        v-for="k in cols"
        :key="k"
        :label="trash && k === 'enabled' ? '删除前状态' : label(key, k)"
        :min-width="widths[k] || 105"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          <button
            v-if="k === 'name' && (key === 'customer' || key === 'users')"
            class="customer-name"
            @click="detail(row)"
          >
            <Portrait :image="row.avatar" :name="row.name" />
            <span
              ><b>{{ row.name }}</b
              ><small v-if="key === 'customer'">{{ row.username || row.contact || '线下客户' }}</small></span
            >
          </button>
          <span
            v-else-if="key === 'customer' && row.username && (k === 'phone' || k === 'email') && !row[k]"
            class="unbound"
            >未绑定</span
          >
          <el-tag
            v-else-if="k === 'status' && row.store_id && row.status === 'COMPLETED'"
            :title="canRemove ? blocked(row) : undefined"
            :type="row.received_at ? 'success' : 'warning'"
            >{{ row.received_at ? '已签收' : row.shipped_at ? '已发货' : '待发货' }}</el-tag
          >
          <el-tag
            v-else-if="['status', 'enabled', 'success'].includes(k)"
            :title="k === 'status' && canRemove ? blocked(row) : undefined"
            :type="tag(row[k])"
            effect="light"
            >{{ display(k, row[k]) }}</el-tag
          >
          <span
            v-else
            :class="{
              neg: (k === 'available' && row[k] < row.safety) || (k === 'delta' && row[k] < 0),
              pos: k === 'delta' && row[k] > 0,
            }"
            >{{ k === 'delta' && row[k] > 0 ? '+' : '' }}{{ display(k, row[k], refs) }}</span
          >
        </template>
      </el-table-column>
      <el-table-column v-if="actions" fixed="right" label="操作" :width="actionWidth">
        <template #default="{ row }">
          <el-button v-if="key !== 'roles' || trash" link type="primary" @click="detail(row)">详情</el-button>
          <template v-if="trash">
            <el-button link type="success" :disabled="working || loading" @click="remove(row)"
              >恢复</el-button
            >
            <span class="row-delete" :title="purgeBlocked(row)">
              <el-button
                link
                type="danger"
                :disabled="working || loading || !!purgeBlocked(row)"
                @click="remove(row, true)"
                >彻底删除</el-button
              >
            </span>
          </template>
          <template v-else-if="isOrder">
            <el-button
              v-if="row.store_id && row.status === 'COMPLETED' && !row.shipped_at"
              type="primary"
              link
              @click="shipment = { id: row.id, carrier: '', trackingNo: '' }"
              >登记发货</el-button
            >
            <template v-if="canEdit">
              <template v-if="row.status === 'DRAFT'"
                ><el-button link type="primary" @click="editing = row">编辑</el-button
                ><el-button link type="primary" @click="act(row, 'submit', '提交')">提交</el-button></template
              >
              <template v-if="row.status === 'PENDING'"
                ><el-button link type="primary" @click="act(row, 'approve', '审核通过')">通过</el-button
                ><el-button link type="danger" @click="act(row, 'reject', '驳回')">驳回</el-button></template
              >
              <el-button
                v-if="key === 'purchase' && row.status === 'APPROVED'"
                link
                type="primary"
                @click="router.push('/inbound/list?warehouse=' + row.warehouse_id + '&purchase=' + row.id)"
                >创建入库</el-button
              >
            </template>
            <el-button
              v-if="key !== 'purchase' && row.status === 'APPROVED'"
              link
              type="primary"
              @click="act(row, 'confirm', '执行')"
              >确认{{ objects[key].slice(0, 2) }}</el-button
            >
            <el-button
              v-if="canEdit && !['COMPLETED', 'CANCELLED'].includes(row.status)"
              link
              type="danger"
              @click="act(row, 'cancel', '取消')"
              >取消</el-button
            >
            <el-button
              v-if="canRemove && !blocked(row)"
              type="danger"
              link
              :disabled="working || loading"
              @click="remove(row)"
              >删除</el-button
            >
          </template>
          <template v-else-if="key === 'inventory' && s.can('stock')">
            <el-button link type="primary" @click="adjust(row, 'safety', '安全库存')">安全库存</el-button
            ><el-button link type="primary" @click="adjust(row, 'lock', '锁定')">锁定</el-button
            ><el-button link type="primary" @click="adjust(row, 'unlock', '解锁')">解锁</el-button>
          </template>
          <el-button
            v-else-if="key === 'alerts' && row.status === 'OPEN'"
            link
            type="primary"
            @click="adjust(row, 'handle', '处理预警')"
            >处理</el-button
          >
          <el-button v-else-if="key === 'roles' && row.id !== 1" link type="primary" @click="editing = row"
            >配置权限</el-button
          >
          <el-button
            v-else-if="key === 'permissions'"
            link
            type="primary"
            @click="router.push('/system/roles')"
            >分配</el-button
          >
          <template v-else-if="isMaster || key === 'users'">
            <el-button v-if="canEdit" link type="primary" @click="editing = row">编辑</el-button>
            <el-button
              v-if="key === 'product'"
              link
              type="primary"
              @click="router.push('/inventory/list?product=' + row.id)"
              >库存</el-button
            >
            <el-button
              v-if="['supplier', 'customer'].includes(key) && s.can('order')"
              link
              type="primary"
              @click="
                router.push('/' + (key === 'supplier' ? 'purchase' : 'outbound') + '/list?partner=' + row.id)
              "
              >历史</el-button
            >
          </template>
          <span v-if="canRemove && !trash && !isOrder" :title="blocked(row)" class="row-delete">
            <el-button
              link
              type="danger"
              :disabled="working || loading || !!blocked(row)"
              @click="remove(row)"
              >删除</el-button
            >
          </span>
        </template>
      </el-table-column>
    </el-table>
    <el-pagination
      v-model:current-page="filter.page"
      v-model:page-size="filter.size"
      :total="total"
      :page-sizes="[15, 30, 50]"
      layout="total, sizes, prev, pager, next"
      @change="load"
    />
  </div>
  <component
    :is="isOrder ? OrderEditor : Editor"
    v-if="editing"
    :kind="key"
    :row="editing"
    @close="editing = undefined"
    @saved="saved"
  />
  <el-dialog :model-value="!!shipment" @close="shipment = undefined" title="登记发货" width="min(460px,94vw)">
    <el-form v-if="shipment" label-position="top">
      <el-form-item label="承运方" required
        ><el-input v-model="shipment.carrier" maxlength="50" placeholder="承运方名称"
      /></el-form-item>
      <el-form-item label="运单号" required
        ><el-input v-model="shipment.trackingNo" maxlength="64" placeholder="运单号"
      /></el-form-item>
    </el-form>
    <template #footer
      ><el-button @click="shipment = undefined">取消</el-button
      ><el-button type="primary" :loading="shipping" @click="ship">确认发货</el-button></template
    >
  </el-dialog>
  <el-drawer
    :model-value="!!details"
    @close="details = undefined"
    :class="{ 'customer-drawer': key === 'customer' }"
    :title="key === 'customer' ? '客户详情' : title + ' · 详情'"
    size="min(680px,96vw)"
  >
    <template v-if="details">
      <CustomerDetail v-if="key === 'customer'" :readonly="trash" :row="details" @updated="customerUpdated" />
      <div class="staff-name" v-if="key === 'users'">
        <Portrait :name="details.name" :image="details.avatar" :size="58" />{{ details.name }}
      </div>
      <el-descriptions v-if="key !== 'customer'" border :column="2">
        <template v-for="(v, k) in details" :key="k">
          <el-descriptions-item
            v-if="
              !['records', 'items', 'password'].includes(String(k)) &&
              !String(k).endsWith('_id') &&
              label(key, String(k)) !== k
            "
            :label="label(key, String(k))"
          >
            <el-image v-if="k === 'image' && v" :src="v" style="width: 90px" referrerpolicy="no-referrer" />
            <template v-else>{{ display(String(k), v, refs) }}</template>
          </el-descriptions-item>
        </template>
      </el-descriptions>
      <el-button
        v-if="key === 'inventory'"
        type="primary"
        @click="
          router.push(
            '/inventory/transactions?warehouse=' + details.warehouse_id + '&product=' + details.product_id,
          )
        "
        >查看该仓库商品流水</el-button
      >
      <el-table v-if="details.items" :data="details.items">
        <el-table-column prop="name" label="商品" min-width="130" />
        <el-table-column prop="qty" :label="key === 'stocktake' ? '实盘' : '数量'" />
        <el-table-column v-if="key === 'purchase'" prop="received" label="已收货" />
        <el-table-column v-if="key === 'stocktake'" prop="book_qty" label="账面" />
        <el-table-column v-if="key === 'stocktake'" prop="difference" label="差异" />
        <el-table-column v-else prop="price" label="单价" />
      </el-table>
      <el-table v-if="details.records" :data="details.records"
        ><el-table-column prop="note" label="处理记录" /><el-table-column
          prop="operator"
          label="操作人"
        /><el-table-column label="时间"
          ><template #default="{ row }">{{
            display('created_at', row.created_at)
          }}</template></el-table-column
        ></el-table
      >
    </template>
  </el-drawer>
</template>

<style scoped>
.selected-info {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 4px 12px;
  font-size: 13px;
  background: #e8efff;
  color: #47648d;
  border-radius: 8px;
}
.selected-info strong {
  color: #245deb;
}
.row-delete {
  display: inline-flex;
  margin-left: 8px;
}
.recycle-notice {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #925219;
  background: #fff7e9;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 14px;
  font-size: 13px;
}
.heading {
  flex-wrap: wrap;
}

:global(.removal-items) {
  list-style: none;
  padding: 8px 12px;
  margin: 12px 0 0;
  max-height: 170px;
  overflow: auto;
  border-radius: 8px;
  background: #f5f7fb;
  color: #445777;
  font-size: 13px;
  overflow-wrap: anywhere;
}
:global(.removal-items li) {
  padding: 4px 0;
}

.customer-name,
.staff-name {
  display: flex;
  align-items: center;
  gap: 11px;
  text-align: left;
  padding: 0;
  max-width: 100%;
}
.customer-name span {
  display: grid;
  min-width: 0;
}
.customer-name b,
.customer-name small {
  font-size: 14px;
  font-weight: 550;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.5;
  white-space: nowrap;
}
.customer-name small,
.unbound {
  color: #8190a9;
  font-size: 12px;
  font-weight: 400;
}
.staff-name {
  margin-bottom: 20px;
  font-size: 18px;
  font-weight: 600;
}
</style>
