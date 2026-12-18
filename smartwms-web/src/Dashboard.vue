<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  Layers,
  PackagePlus,
  PackageMinus,
  BellRing,
  Warehouse,
  Boxes,
  Truck,
  Users,
  ArrowUpRight,
  ChevronRight,
} from 'lucide-vue-next'
import { get, options, type Row, useSession } from './api'
import { display } from './schema'
import Chart from './Chart.vue'
const s = useSession(),
  router = useRouter(),
  stats = useRoute().meta.key === 'statistics'
const data = ref<Row>(),
  wh = ref<number>(),
  warehouses = ref<Row[]>([]),
  loading = ref(true),
  alerts = ref<Row[]>([]),
  recent = ref<Row[]>([])
let sequence = 0
async function load() {
  const id = ++sequence
  loading.value = true
  const args = { warehouse: wh.value, size: 5 }
  try {
    const [d, a, t] = await Promise.all([
      get('/stats', args),
      s.can('stock') ? get('/alerts', { ...args, status: 'OPEN' }) : { rows: [] },
      get('/transactions', args),
    ])
    if (id === sequence) {
      data.value = d
      alerts.value = a.rows
      recent.value = t.rows
    }
  } finally {
    if (id === sequence) loading.value = false
  }
}
onMounted(async () => {
  load()
  warehouses.value = await options('warehouse')
})
function go(path: string) {
  if (path) router.push({ path, query: { warehouse: wh.value } })
}
const metrics = computed(() => [
  { name: '当前库存总量', value: data.value?.qty, icon: Layers, path: '/inventory/list', color: '#336afa' },
  {
    name: '今日入库数量',
    value: data.value?.today.incoming,
    icon: PackagePlus,
    path: '/inventory/transactions?status=inbound',
    color: '#08a886',
  },
  {
    name: '今日出库数量',
    value: data.value?.today.outgoing,
    icon: PackageMinus,
    path: '/inventory/transactions?status=outbound',
    color: '#8261eb',
  },
  {
    name: '待处理预警',
    value: data.value?.alerts,
    icon: BellRing,
    path: s.can('stock') ? '/inventory/alerts?status=OPEN' : '',
    color: '#ef8729',
  },
])
function visit(path: string) {
  if (!path) return
  const [p, q] = path.split('?')
  const day = p === '/inventory/transactions' ? data.value?.todayDate : undefined
  router.push({ path: p, query: { warehouse: wh.value, status: q?.split('=')[1], from: day, to: day } })
}
const basics = computed(() => [
  { name: '仓库', icon: Warehouse, n: data.value?.warehouse },
  { name: '商品', icon: Boxes, n: data.value?.product },
  { name: '供应商', icon: Truck, n: data.value?.supplier },
  { name: '客户', icon: Users, n: data.value?.customer },
])
const palette = ['#386cf7', '#21bfaa', '#8b76f1', '#ffa352', '#58b5fa', '#e97290']
const axis = {
  axisLine: { show: false },
  axisTick: { show: false },
  axisLabel: { color: '#8591a7' },
  splitLine: { lineStyle: { color: '#e8edf5', type: 'dashed' } },
}
const legend = {
  right: 6,
  top: 4,
  icon: 'circle',
  itemWidth: 9,
  itemHeight: 9,
  textStyle: { color: '#596882' },
}
function graph(keys: string[], series: Row[]) {
  return {
    color: palette,
    legend,
    tooltip: { trigger: 'axis' },
    grid: { top: 52, bottom: 28, left: 12, right: 18, containLabel: true },
    xAxis: { ...axis, type: 'category', data: keys, splitLine: { show: false } },
    yAxis: { ...axis, type: 'value', minInterval: 1 },
    series,
  }
}
function pie(list: Row[]) {
  return {
    color: palette,
    tooltip: { trigger: 'item' },
    legend: { ...legend, type: 'scroll', top: 'auto', bottom: 9, left: 'center' },
    series: [
      {
        type: 'pie',
        radius: ['50%', '72%'],
        center: ['50%', '44%'],
        itemStyle: { borderWidth: 3, borderColor: '#fff', borderRadius: 5 },
        label: { show: false },
        data: list,
      },
    ],
  }
}
const trend = computed(() => {
  const d = data.value!
  const days = Array.from({ length: 7 }, (_, i) =>
    new Date(Date.parse(d.todayDate) - 86400000 * (6 - i)).toISOString().slice(0, 10),
  )
  return graph(
    days.map((x) => x.slice(5).replace('-', '/')),
    ['incoming', 'outgoing'].map((k, i) => ({
      name: i ? '出库' : '入库',
      type: 'line',
      smooth: 0.32,
      symbolSize: 7,
      lineStyle: { width: 3 },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0,
          y: 0,
          x2: 0,
          y2: 1,
          colorStops: [
            { offset: 0, color: palette[i] + '42' },
            { offset: 1, color: palette[i] + '02' },
          ],
        },
      },
      data: days.map((day) => d.trend.find((x: Row) => x.day_key === day)?.[k] || 0),
    })),
  )
})
const amounts = computed(() => {
  const d = data.value!
  const months = [...new Set<string>([...d.purchase, ...d.outbound].map((x) => x.month_key))]
    .sort()
    .slice(-12)
  return graph(
    months,
    ['purchase', 'outbound'].map((k, i) => ({
      name: i ? '出库金额' : '采购金额',
      type: 'bar',
      barMaxWidth: 35,
      itemStyle: { borderRadius: [4, 4, 0, 0] },
      data: months.map((m) => d[k].find((x: Row) => x.month_key === m)?.amount || 0),
    })),
  )
})
const top = computed(() =>
  graph(
    data.value!.top.map((x: Row) => x.name),
    [
      {
        type: 'bar',
        barMaxWidth: 36,
        itemStyle: { borderRadius: [5, 5, 0, 0] },
        data: data.value!.top.map((x: Row) => x.value),
      },
    ],
  ),
)
</script>
<template>
  <div class="heading">
    <h2>{{ stats ? '数据统计' : '仓储概览' }}</h2>
    <span class="date">{{ data?.todayDate }}</span><i class="push" />
    <el-select v-model="wh" clearable placeholder="全部仓库" @change="load"
      ><el-option v-for="w in warehouses" :key="w.id" :value="w.id" :label="w.name"
    /></el-select>
  </div>
  <div v-loading="loading" class="board">
    <template v-if="data">
      <div class="metrics">
        <div
          v-for="m in metrics"
          :key="m.name"
          class="panel metric"
          :style="{ '--tone': m.color, cursor: m.path ? 'pointer' : 'auto' }"
          @click="visit(m.path)"
        >
          <div class="badge"><component :is="m.icon" :size="24" /></div>
          <div>
            <span>{{ m.name }}</span><strong>{{ Number(m.value).toLocaleString() }}</strong>
          </div>
          <ArrowUpRight v-if="m.path" class="corner" :size="16" />
        </div>
      </div>
      <div class="charts">
        <div class="panel">
          <h3>近 7 天出入库趋势</h3>
          <Chart :option="trend" />
        </div>
        <div class="panel donut">
          <h3>仓库库存分布</h3>
          <template v-if="data.qty > 0"
            ><Chart :option="pie(data.distribution)" />
            <div class="center">
              <b>{{ Number(data.qty).toLocaleString() }}</b>库存总量
            </div></template
          ><el-empty v-else description="暂无库存" />
        </div>
      </div>
      <div class="panel basics" title="商品、供应商和客户按全局基础资料统计">
        <div v-for="m in basics" :key="m.name">
          <component :is="m.icon" :size="19" />{{ m.name }}<strong>{{ m.n }}</strong>
        </div>
      </div>
      <div v-if="stats" class="charts">
        <div class="panel">
          <h3>商品库存 TOP 10</h3>
          <Chart v-if="data.top.length" :option="top" /><el-empty v-else />
        </div>
        <div class="panel">
          <h3>商品分类占比</h3>
          <Chart :option="pie(data.categories)" />
        </div>
        <div class="panel wide">
          <h3>月度已完成单据金额（元）</h3>
          <Chart v-if="data.purchase.length || data.outbound.length" :option="amounts" /><el-empty v-else />
        </div>
      </div>
      <div v-else class="charts">
        <div class="panel">
          <h3>
            最近库存流水<button @click="go('/inventory/transactions')">
              查看全部<ChevronRight :size="14" />
            </button>
          </h3>
          <el-table :data="recent"
            ><el-table-column prop="product" label="商品" min-width="120" show-overflow-tooltip />
            <el-table-column prop="warehouse" label="仓库" min-width="110" />
            <el-table-column label="类型" width="75"
              ><template #default="{ row }">{{ display('kind', row.kind) }}</template></el-table-column
            >
            <el-table-column label="变动量" width="80"
              ><template #default="{ row }"
                ><b :class="row.delta < 0 ? 'neg' : 'pos'"
                  >{{ row.delta > 0 ? '+' : '' }}{{ row.delta }}</b
                ></template
              ></el-table-column
            >
            <el-table-column label="操作时间" min-width="115"
              ><template #default="{ row }">{{
                display('created_at', row.created_at).slice(5, 16)
              }}</template></el-table-column
            >
          </el-table>
        </div>
        <div class="panel" v-if="s.can('stock')">
          <h3>
            库存预警<button @click="visit('/inventory/alerts?status=OPEN')">
              查看全部<ChevronRight :size="14" />
            </button>
          </h3>
          <el-empty v-if="!alerts.length" description="暂无待处理预警" :image-size="90" />
          <div v-for="r in alerts" :key="r.id" class="alert-row">
            <div>
              {{ r.product }}<small>{{ r.warehouse }}</small>
            </div>
            <i class="push" /><span
              >可用 <b>{{ r.available }}</b> / 安全 {{ r.safety }}</span
            >
          </div>
        </div>
      </div>
    </template>
  </div>
</template>
