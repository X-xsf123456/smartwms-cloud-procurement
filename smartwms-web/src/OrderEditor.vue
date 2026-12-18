<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { get, post, options, confirmAction, type Row } from './api'
import { objects, partnerLabels, money } from './schema'
const props = defineProps<{ kind: string; row: Row }>()
const emit = defineEmits(['close', 'saved'])
const key = props.kind,
  id = props.row.id,
  taking = key === 'stocktake',
  receiving = key === 'inbound'
const wh = ref<number>(),
  partner = ref<number>(),
  remark = ref(''),
  lines = ref<Row[]>([])
const warehouses = ref<Row[]>([]),
  partners = ref<Row[]>([]),
  products = ref<Row[]>([]),
  inventory = ref<Row[]>([])
const busy = ref(true),
  saving = ref(false),
  loadingPurchase = ref(false)
let purchaseSequence = 0
const partnerKey: Record<string, string> = { purchase: 'supplier', inbound: 'purchase', outbound: 'customer' }
const linked = computed(() => receiving && !!partner.value)
const total = computed(() => lines.value.reduce((a, x) => a + x.price * x.qty, 0))
const validPartners = computed(() =>
  partners.value.filter((x) =>
    receiving ? x.status === 'APPROVED' && x.warehouse_id === wh.value : x.enabled,
  ),
)
function info(line: Row) {
  return inventory.value.find((x) => x.product_id === line.product_id && x.warehouse_id === wh.value)
}
function selectProduct(line: Row) {
  const p = products.value.find((x) => x.id === line.product_id)
  line.price = key === 'outbound' ? p?.price : p?.cost
  if (taking) {
    line.qty = info(line)?.qty ?? 0
    line.book_version = info(line)?.version ?? 0
  }
}
function stale(line: Row) {
  return taking && !!line.product_id && line.book_version !== (info(line)?.version ?? 0)
}
const needsRecount = computed(() => lines.value.some(stale))
function recount() {
  for (const line of lines.value.filter(stale)) {
    line.book_version = info(line)?.version ?? 0
    line.qty = null
  }
}
function add() {
  lines.value.push({ qty: taking ? 0 : 1, price: 0 })
}
function reset() {
  purchaseSequence++
  loadingPurchase.value = false
  partner.value = undefined
  lines.value = []
  add()
}
async function loadPurchase() {
  if (!receiving) return
  if (!partner.value) {
    reset()
    return
  }
  const sequence = ++purchaseSequence
  lines.value = []
  loadingPurchase.value = true
  try {
    const r = await get('/orders/purchase/' + partner.value)
    if (sequence !== purchaseSequence) return
    lines.value = r.items
      .filter((x: Row) => x.qty > x.received)
      .map((x: Row) => ({ ...x, qty: x.qty - x.received, limit: x.qty - x.received }))
  } finally {
    if (sequence === purchaseSequence) loadingPurchase.value = false
  }
}
onMounted(async () => {
  try {
    const [ws, ps, inv, partnersList] = await Promise.all([
      options('warehouse'),
      options('product'),
      options('inventory'),
      taking ? [] : options(partnerKey[key]),
    ])
    warehouses.value = ws.filter((x) => x.enabled)
    products.value = ps.filter((x) => taking || x.enabled)
    inventory.value = inv
    partners.value = partnersList
    wh.value = props.row.warehouse_id || warehouses.value[0]?.id
    if (id) {
      const r = await get('/orders/' + key + '/' + id)
      remark.value = r.remark || ''
      partner.value = r[partnerKey[key] + '_id']
      lines.value = r.items
    } else if (props.row.purchase_id) {
      partner.value = props.row.purchase_id
      await loadPurchase()
    } else add()
  } finally {
    busy.value = false
  }
})
async function save() {
  if (!wh.value || (key === 'purchase' && !partner.value) || !lines.value.length)
    return ElMessage.warning('请填写仓库、关联信息与明细')
  if (needsRecount.value) return ElMessage.warning('请先重新盘点变动商品')
  const items = lines.value.map(({ product_id, price, qty, book_version }) => ({
    product_id,
    book_version: taking ? book_version : undefined,
    qty,
    price: taking ? 0 : price,
  }))
  if (
    items.some(
      (x) => !x.product_id || !Number.isInteger(x.qty) || x.qty < (taking ? 0 : 1) || x.price == null,
    ) ||
    new Set(items.map((x) => x.product_id)).size !== items.length
  )
    return ElMessage.warning('请检查商品、数量和单价，商品不能重复')
  if (!(await confirmAction('确定保存草稿？提交审核后将无法编辑。'))) return
  saving.value = true
  try {
    await post('/orders/' + key + (id ? '/' + id : ''), {
      warehouse_id: wh.value,
      partner_id: partner.value || null,
      remark: remark.value,
      items,
    })
    ElMessage.success('草稿已保存')
    emit('saved')
  } catch (error: any) {
    if (taking && error.response?.status === 409) inventory.value = await options('inventory')
    throw error
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <el-dialog
    :model-value="true"
    :title="(id ? '编辑' : '新建') + objects[key]"
    width="min(880px,95vw)"
    @close="emit('close')"
    :close-on-click-modal="false"
  >
    <div v-loading="busy">
      <el-form class="edit-form" label-position="top">
        <el-form-item label="作业仓库" required
          ><el-select v-model="wh" :disabled="!!id" @change="reset">
            <el-option v-for="x in warehouses" :key="x.id" :value="x.id" :label="x.name" /></el-select
        ></el-form-item>
        <el-form-item v-if="!taking" :label="partnerLabels[key]" :required="key === 'purchase'">
          <el-select
            filterable
            clearable
            v-model="partner"
            @change="loadPurchase"
            :placeholder="receiving ? '留空为其他入库' : key === 'outbound' ? '留空为其他出库' : '选择供应商'"
          >
            <el-option v-for="x in validPartners" :key="x.id" :value="x.id" :label="x.order_no || x.name" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-alert
        v-if="needsRecount"
        type="warning"
        :closable="false"
        show-icon
        title="库存已变化，请重新核对标记商品。其他实盘数量将保留。"
      >
        <el-button link type="primary" @click="recount">重新盘点变动商品</el-button>
      </el-alert>
      <el-table v-loading="loadingPurchase" :data="lines" max-height="350">
        <el-table-column label="商品 / SKU" min-width="205"
          ><template #default="{ row }">
            <el-select filterable v-model="row.product_id" :disabled="linked" @change="selectProduct(row)">
              <el-option v-for="p in products" :key="p.id" :value="p.id" :label="p.name + ' · ' + p.code" />
            </el-select> </template
        ></el-table-column>
        <el-table-column :label="taking ? '账面数量' : '可用库存'" width="95"
          ><template #default="{ row }"
            >{{ (taking ? info(row)?.qty : info(row)?.available) ?? 0
            }}<el-tag v-if="stale(row)" type="warning" size="small">已变化</el-tag></template
          ></el-table-column
        >
        <el-table-column :label="taking ? '实盘数量' : '数量'" width="144"
          ><template #default="{ row }">
            <el-input-number
              v-model="row.qty"
              :disabled="stale(row)"
              :max="row.limit ?? 1000000000"
              :min="taking ? 0 : 1"
              :precision="0"
              controls-position="right"
            /> </template
        ></el-table-column>
        <el-table-column v-if="!taking" label="单价 (元)" width="140"
          ><template #default="{ row }">
            <el-input-number
              v-model="row.price"
              :min="0"
              :precision="2"
              :controls="false"
              :disabled="linked"
            /> </template
        ></el-table-column>
        <el-table-column :label="taking ? '差异' : '小计'" width="110"
          ><template #default="{ row }">{{
            taking
              ? stale(row) || row.qty == null
                ? '—'
                : row.qty - (info(row)?.qty ?? 0)
              : money(row.qty * row.price)
          }}</template></el-table-column
        >
        <el-table-column width="65"
          ><template #default="{ $index }"
            ><el-button link type="danger" @click="lines.splice($index, 1)">移除</el-button></template
          ></el-table-column
        >
      </el-table>
      <div class="toolbar">
        <el-button v-if="!linked" @click="add">＋ 添加商品</el-button><i class="push" /><b v-if="!taking"
          >合计 {{ money(total) }}</b
        >
      </div>
      <el-input v-model="remark" maxlength="500" placeholder="单据备注（可选）" />
    </div>
    <template #footer
      ><el-button @click="emit('close')">取消</el-button
      ><el-button
        type="primary"
        @click="save"
        :loading="saving"
        :disabled="busy || loadingPurchase || needsRecount"
        >保存草稿</el-button
      ></template
    >
  </el-dialog>
</template>
