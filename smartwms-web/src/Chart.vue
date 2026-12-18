<script setup lang="ts">
import { ref, onMounted, onBeforeUnmount, watch } from 'vue'
import { init, use, type ECharts } from 'echarts/core'
import { LineChart, BarChart, PieChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, LegendComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { Row } from './api'
use([LineChart, BarChart, PieChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])
const props = defineProps<{ option: Row }>(),
  el = ref<HTMLElement>()
let chart: ECharts
const observer = new ResizeObserver(() => chart?.resize())
onMounted(() => {
  chart = init(el.value!)
  observer.observe(el.value!)
  chart.setOption(props.option)
})
watch(
  () => props.option,
  (o) => chart?.setOption(o, true),
)
onBeforeUnmount(() => {
  observer.disconnect()
  chart?.dispose()
})
</script>
<template><div class="chart" ref="el"></div></template>
