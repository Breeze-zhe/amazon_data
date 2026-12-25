<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import {
  GridComponent,
  LegendComponent,
  MarkAreaComponent,
  MarkLineComponent,
  MarkPointComponent,
  TooltipComponent,
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import type { EChartsType } from 'echarts/core'
import type { EChartsOption } from 'echarts'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchInventoryAnalysis, fetchInventoryForecast, setInventoryIgnore } from '@/api/inventory'
import { useAuthStore } from '@/stores/auth'
import type { InventoryAnalysis, InventoryAnalysisRow, InventoryForecast, InventoryForecastBatch } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<InventoryAnalysisRow[]>([])
const categories = ref<InventoryAnalysis['categories']>([])
const summary = ref<InventoryAnalysis['summary']>({
  total_inventory: 0,
  sku_count: 0,
  sellable_inventory: 0,
  in_transit_inventory: 0,
})
const ignoredCount = ref(0)
const today = ref('')
const nextWednesday = ref('')
const category = ref('正在断货')
const search = ref('')
const ignoredView = ref(false)
const loading = ref(false)
const errorMessage = ref('')

const forecastVisible = ref(false)
const forecastRow = ref<InventoryAnalysisRow | null>(null)
const forecast = ref<InventoryForecast | null>(null)
const forecastLoading = ref(false)
const forecastError = ref('')
const forecastMonthly = ref<number | undefined>(undefined)
const forecastDays = ref(180)

interface TestBatchItem {
  quantity: number
  shipDate: string
  transportMode: string
  transitDays?: number
  arrivalDate?: string
}

const testItems = ref<TestBatchItem[]>([])
const testFormVisible = ref(false)
const testForm = ref<TestBatchItem>({ quantity: 50, shipDate: '', transportMode: '海运', transitDays: undefined, arrivalDate: '' })

function todayIso(): string {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

function openTestForm() {
  const t = forecast.value?.transit_days
  testForm.value = {
    quantity: 50,
    shipDate: todayIso(),
    transportMode: '海运',
    transitDays: t?.sea === null || t?.sea === undefined ? undefined : t.sea,
    arrivalDate: '',
  }
  testFormVisible.value = true
}

function onTestModeChange(mode: string) {
  const t = forecast.value?.transit_days
  const value = mode === '空运' ? t?.air : t?.sea
  testForm.value.transitDays = value === null || value === undefined ? undefined : value
}

function cancelTestForm() {
  testFormVisible.value = false
}

/** 关闭弹窗后清空测试货件（仅当次窗口模拟，不保存） */
function clearTestState() {
  testItems.value = []
  testFormVisible.value = false
  disposeChart()
}

function confirmTestForm() {
  const form = testForm.value
  if (!form.quantity || Number(form.quantity) <= 0) {
    ElMessage.warning('请输入大于 0 的数量')
    return
  }
  if (!form.shipDate) {
    ElMessage.warning('请选择发运日')
    return
  }
  testItems.value.push({
    quantity: Math.floor(Number(form.quantity)),
    shipDate: form.shipDate,
    transportMode: form.transportMode,
    transitDays: form.transitDays,
    arrivalDate: form.arrivalDate || undefined,
  })
  testFormVisible.value = false
  loadForecast()
}

function buildTestsParam(): string | undefined {
  if (!testItems.value.length) return undefined
  return JSON.stringify(testItems.value.map((item) => ({
    quantity: item.quantity,
    shipDate: item.shipDate,
    transportMode: item.transportMode,
    transitDays: item.transitDays ?? null,
    arrivalDate: item.arrivalDate || null,
  })))
}

function editTestQty(row: InventoryForecastBatch) {
  const index = row.testIndex
  if (index === null || index === undefined) return
  const item = testItems.value[index]
  if (!item) return
  ElMessageBox.prompt('请输入新的数量', '修改测试货件数量', {
    inputValue: String(item.quantity),
    inputPattern: /^\d+$/,
    inputErrorMessage: '请输入正整数',
    confirmButtonText: '确定',
    cancelButtonText: '取消',
  }).then(({ value }) => {
    const qty = Number(value)
    if (!qty || qty <= 0) {
      ElMessage.warning('请输入大于 0 的数量')
      return
    }
    item.quantity = Math.floor(qty)
    loadForecast()
  }).catch(() => {})
}

function removeTestBatch(row: InventoryForecastBatch) {
  const index = row.testIndex
  if (index === null || index === undefined) return
  testItems.value.splice(index, 1)
  loadForecast()
}

const cards = computed(() => [
  { label: '总库存', value: summary.value.total_inventory, hint: '最近一次导入的总库存合计' },
  { label: 'SKU 数量', value: summary.value.sku_count, hint: '在跟进链接数（seller_sku + 站点简称）' },
  { label: '可售库存', value: summary.value.sellable_inventory, hint: '在库合计（在售为 0 即判定断货）' },
  { label: '在途库存', value: summary.value.in_transit_inventory, hint: '在途合计' },
])

const ruleText = computed(() => {
  const next = nextWednesday.value ? `下一个下单周三为 ${nextWednesday.value}` : ''
  return `备货仅每周三可下单、下单后 8 天发出。${next ? `${next}，` : ''}备货时间窗 = 从下一个周三到「最后一个还赶得上断货日」的周三：在此区间下单，货到前不会断货；越接近最晚日下单越不冗余。断货判定：在售（在库）为 0；日均销 = 订单近 30 天销售量 ÷ 30；在途天数 = 交期均值 + 头程到货天数（按销售建议头程方式取值：选了空运取空运到货天数，其他方式或未填写统一取快海到货天数）+ 快递到货天数。六个分类：正在断货／未来不可避免断货窗（本周下单也来不及，需空运调拨）／本周必须备货／下周三前备货／下下周三前备货／第4周前备货。同一 SKU 可同时出现在多个分类（不去重）：已断货或不可避免时，若本周不备会在下周三前出现新窗口，也会同时归入「本周必须备货」。建议发货量 = 不出现库龄 90+ 的最大量。`
})

function urgencyTagType(value: string): 'danger' | 'warning' | 'primary' | 'info' | 'success' {
  if (value === '已断货') return 'danger'
  if (value === '不可避免断货') return 'danger'
  if (value === '本周必须备货') return 'warning'
  if (value === '下周三前备货') return 'primary'
  if (value === '下下周三前备货' || value === '第4周前备货') return 'info'
  return 'success'
}

async function loadAnalysis() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchInventoryAnalysis({
      category: category.value,
      search: search.value,
      ignored: ignoredView.value,
    })
    rows.value = result.rows
    categories.value = result.categories
    summary.value = result.summary
    ignoredCount.value = result.ignored_count
    today.value = result.today
    nextWednesday.value = result.next_wednesday
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function selectCategory(key: string) {
  category.value = key
  loadAnalysis()
}

function toggleIgnoredView() {
  ignoredView.value = !ignoredView.value
  loadAnalysis()
}

function handleSearch() {
  loadAnalysis()
}

function handleRefresh() {
  loadAnalysis()
}

async function handleIgnore(row: InventoryAnalysisRow, ignored: boolean) {
  try {
    await setInventoryIgnore(row.sellerSkuSite, ignored)
    ElMessage.success(ignored ? '已忽略该 SKU' : '已恢复该 SKU')
    await loadAnalysis()
    if (forecastVisible.value) forecastVisible.value = false
  } catch (error) {
    ElMessage.error(`操作失败：${(error as Error).message}`)
  }
}

function openForecast(row: InventoryAnalysisRow) {
  forecastRow.value = row
  disposeChart()
  testItems.value = []
  testFormVisible.value = false
  forecast.value = null
  forecastError.value = ''
  forecastMonthly.value = undefined
  forecastDays.value = 180
  forecastVisible.value = true
  loadForecast()
}

async function loadForecast() {
  const row = forecastRow.value
  if (!row) return
  forecastLoading.value = true
  forecastError.value = ''
  try {
    const days = Number(forecastDays.value) > 0 ? Number(forecastDays.value) : 180
    forecastDays.value = days
    const monthly = forecastMonthly.value !== undefined && forecastMonthly.value !== null && forecastMonthly.value !== null
      ? Number(forecastMonthly.value)
      : undefined
    const result = await fetchInventoryForecast({
      seller_sku_site: row.sellerSkuSite,
      monthly_sales: monthly && monthly > 0 ? monthly : undefined,
      days,
      tests: buildTestsParam(),
    })
    forecast.value = result
    if (result.summary.monthlySalesManual) {
      forecastMonthly.value = result.summary.monthlySalesUsed
    }
  } catch (error) {
    forecastError.value = (error as Error).message
  } finally {
    forecastLoading.value = false
  }
}

function resetMonthly() {
  forecastMonthly.value = undefined
  loadForecast()
}

function recalc() {
  if (forecastMonthly.value !== undefined && forecastMonthly.value !== null && Number(forecastMonthly.value) <= 0) {
    forecastMonthly.value = undefined
  }
  loadForecast()
}

const forecastTitle = computed(() => {
  const name = forecast.value?.summary.productName || forecastRow.value?.productName || ''
  return name ? `库存情况预警-${name}` : '库存情况预警'
})

function transitText(value: number | null | undefined): string {
  return value === null || value === undefined ? '—' : `${value}天`
}

function transitBreakdown(kind: 'sea' | 'air'): string {
  const t = forecast.value?.transit_days
  if (!t) return ''
  const lead = kind === 'sea' ? t.sea_lead : t.air_lead
  const first = kind === 'sea' ? t.sea_first : t.air_first
  const express = kind === 'sea' ? t.sea_express : t.air_express
  if (lead === null || lead === undefined || first === null || first === undefined) return ''
  const label = kind === 'sea' ? '快海' : '空运'
  const expressValue = express === null || express === undefined ? 0 : express
  return `交期${lead}+${label}${first}+快递${expressValue}`
}

function batchStatusType(status: string): 'success' | 'warning' | 'info' | 'danger' {
  if (status === '在库') return 'success'
  if (status === '在途') return 'warning'
  if (status === '已售罄') return 'danger'
  return 'info'
}

const LAYER_COLORS = ['#2563eb', '#0ea5e9', '#f59e0b', '#10b981', '#8b5cf6', '#ec4899', '#f97316', '#14b8a6', '#a855f7', '#ef4444']

echarts.use([
  LineChart,
  GridComponent,
  TooltipComponent,
  LegendComponent,
  MarkPointComponent,
  MarkLineComponent,
  MarkAreaComponent,
  CanvasRenderer,
])

const chartEl = ref<HTMLDivElement | null>(null)
let chartInstance: EChartsType | null = null
let chartObserver: ResizeObserver | null = null

function disposeChart() {
  if (chartObserver) {
    chartObserver.disconnect()
    chartObserver = null
  }
  if (chartInstance) {
    if (!chartInstance.isDisposed()) chartInstance.dispose()
    chartInstance = null
  }
}

function hexToRgba(hex: string, alpha: number): string {
  const value = hex.replace('#', '')
  const r = parseInt(value.slice(0, 2), 16)
  const g = parseInt(value.slice(2, 4), 16)
  const b = parseInt(value.slice(4, 6), 16)
  return `rgba(${r}, ${g}, ${b}, ${alpha})`
}

function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, (ch) => {
    if (ch === '&') return '&amp;'
    if (ch === '<') return '&lt;'
    if (ch === '>') return '&gt;'
    if (ch === '"') return '&quot;'
    return '&#39;'
  })
}

/**
 * 按库存活跃周期裁剪 X 轴：
 * 起点 = 首个有库存（首批到货）前 7 天，终点 = 最后一个批次归零后 7 天，且不超出后端返回的预测区间。
 */
function trimSeries(data: InventoryForecast) {
  const series = data.series
  const n = series.length
  if (!n) return null
  let firstActive = series.findIndex((p) => p.total > 0)
  if (firstActive < 0) firstActive = 0
  let lastPositive = n - 1
  while (lastPositive > 0 && series[lastPositive].total <= 0) lastPositive -= 1
  const zeroIdx = lastPositive + 1 < n ? lastPositive + 1 : -1
  const startIdx = Math.max(0, firstActive - 7)
  const endIdx = zeroIdx >= 0 ? Math.min(n - 1, zeroIdx + 7) : n - 1
  return {
    startIdx,
    endIdx,
    dates: series.slice(startIdx, endIdx + 1).map((p) => p.date),
    points: series.slice(startIdx, endIdx + 1),
  }
}

function buildChartOption(data: InventoryForecast): EChartsOption | null {
  const trimmed = trimSeries(data)
  if (!trimmed) return null
  const { dates, points } = trimmed
  const batchCount = data.batches.length
  const totals = points.map((p) => p.total)

  const seriesList: Record<string, unknown>[] = []
  const legendData: string[] = []

  for (let j = 0; j < batchCount; j++) {
    const color = LAYER_COLORS[j % LAYER_COLORS.length]
    const name = data.batches[j].name
    const values = points.map((p) => p.remaining[j] ?? 0)
    if (!values.some((v) => v > 0)) continue
    legendData.push(name)
    seriesList.push({
      name,
      type: 'line',
      stack: 'total',
      symbol: 'none',
      showSymbol: false,
      smooth: false,
      connectNulls: false,
      lineStyle: { width: 0, opacity: 0 },
      itemStyle: { color },
      areaStyle: {
        opacity: 1,
        color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
          { offset: 0, color: hexToRgba(color, 0.9) },
          { offset: 1, color: hexToRgba(color, 0.62) },
        ]),
      },
      emphasis: { focus: 'series', areaStyle: { opacity: 1 } },
      blur: { areaStyle: { opacity: 0.08 }, itemStyle: { opacity: 0.08 } },
      z: 2,
      data: values,
    })
  }

  // 总计标签：只标关键波峰（到货/上升点、全局峰值、最后有库存点）与归零点
  const keyIdx = new Set<number>()
  if (totals[0] > 0) keyIdx.add(0)
  for (let i = 1; i < points.length; i++) {
    if (totals[i] > totals[i - 1]) keyIdx.add(i)
  }
  let maxIdx = 0
  for (let i = 1; i < points.length; i++) {
    if (totals[i] > totals[maxIdx]) maxIdx = i
  }
  if (totals[maxIdx] > 0) keyIdx.add(maxIdx)
  let lastPos = -1
  for (let i = points.length - 1; i >= 0; i--) {
    if (totals[i] > 0) {
      lastPos = i
      break
    }
  }
  if (lastPos >= 0) keyIdx.add(lastPos)
  const zeroIdx = points.findIndex((p) => p.total <= 0)

  const markPointData: Record<string, unknown>[] = []
  ;[...keyIdx]
    .sort((a, b) => a - b)
    .slice(0, 8)
    .forEach((i) => {
      markPointData.push({
        coord: [dates[i], totals[i]],
        value: totals[i],
        symbol: 'circle',
        symbolSize: 6,
        itemStyle: { color: '#1f2937', borderColor: '#ffffff', borderWidth: 1.5 },
        label: {
          show: true,
          position: 'top',
          distance: 4,
          formatter: `合计${totals[i]}`,
          color: '#1f2937',
          fontSize: 11,
          fontWeight: 600,
          backgroundColor: 'rgba(255,255,255,0.88)',
          borderColor: '#e5e7eb',
          borderWidth: 1,
          borderRadius: 3,
          padding: [1, 4],
        },
      })
    })
  if (zeroIdx >= 0) {
    markPointData.push({
      coord: [dates[zeroIdx], 0],
      value: 0,
      symbol: 'circle',
      symbolSize: 6,
      itemStyle: { color: '#e11d48', borderColor: '#ffffff', borderWidth: 1.5 },
      label: {
        show: true,
        position: 'top',
        distance: 4,
        formatter: '断货',
        color: '#e11d48',
        fontSize: 11,
        fontWeight: 700,
      },
    })
  }

  // 库龄 90 天标记线（弱化）
  const markLineData: Record<string, unknown>[] = []
  const dateIndex = (date: string) => dates.findIndex((d) => d >= date)
  data.batches.forEach((b) => {
    if (!b.age90Date || b.remainingAtAge90 === null || b.remainingAtAge90 <= 0) return
    const i = dateIndex(b.age90Date)
    if (i < 0 || i >= dates.length) return
    markLineData.push({
      xAxis: dates[i],
      lineStyle: { color: '#f59e0b', type: 'dashed', width: 1, opacity: 0.7 },
      label: {
        formatter: `库龄90天(${b.age90Date.slice(5)})`,
        color: '#d97706',
        fontSize: 10,
        fontWeight: 600,
        position: 'insideEndTop',
      },
    })
  })

  // 无库存 / 断货区间：连续 total <= 0 的日期段，均用浅红底色标识面积
  const zeroSegments: { start: number; end: number }[] = []
  {
    let segStart = -1
    for (let i = 0; i <= points.length; i++) {
      const isZero = i < points.length && points[i].total <= 0
      if (isZero && segStart < 0) segStart = i
      if (!isZero && segStart >= 0) {
        zeroSegments.push({ start: segStart, end: i - 1 })
        segStart = -1
      }
    }
  }
  zeroSegments.forEach((seg) => {
    if (seg.start <= 0) return
    markLineData.push({
      xAxis: dates[seg.start],
      lineStyle: { color: '#f87171', type: 'dashed', width: 1, opacity: 0.85 },
      label: { show: false },
    })
  })

  const markArea = zeroSegments.length
    ? {
        silent: true,
        itemStyle: { color: 'rgba(254, 226, 226, 0.55)' },
        data: zeroSegments.map((seg) => {
          let from = seg.start
          let to = seg.end
          if (to === from) {
            if (from + 1 < dates.length) to = from + 1
            else from = Math.max(0, from - 1)
          }
          return [{ xAxis: dates[from] }, { xAxis: dates[to] }]
        }),
      }
    : undefined

  const markPoint = markPointData.length
    ? { silent: true, animation: false, data: markPointData }
    : undefined
  const markLine = markLineData.length
    ? { silent: true, symbol: 'none', animation: false, data: markLineData }
    : undefined

  // 隐藏的合计线，仅作为 markPoint / markLine / markArea 的载体，不绘制粗黑线
  seriesList.push({
    name: '__total__',
    type: 'line',
    symbol: 'none',
    showSymbol: false,
    smooth: false,
    silent: true,
    lineStyle: { width: 0, opacity: 0 },
    itemStyle: { color: '#1f2937' },
    areaStyle: { opacity: 0 },
    z: 5,
    tooltip: { show: false },
    data: totals,
    markPoint,
    markLine,
    markArea,
  })

  const tooltipFormatter = (params: unknown) => {
    const list = Array.isArray(params) ? params : [params]
    if (!list.length) return ''
    const first = list[0] as { dataIndex?: number }
    const idx = Number(first.dataIndex ?? -1)
    const point = points[idx]
    if (!point) return ''
    const rows: string[] = []
    for (let j = 0; j < batchCount; j++) {
      const remain = point.remaining[j] ?? 0
      if (remain <= 0) continue
      const color = LAYER_COLORS[j % LAYER_COLORS.length]
      rows.push(
        `<div style="display:flex;align-items:center;gap:6px;line-height:1.7;">`
          + `<span style="width:8px;height:8px;border-radius:2px;background:${color};flex:none;"></span>`
          + `<span style="flex:1;max-width:190px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(data.batches[j].name)}</span>`
          + `<b style="margin-left:10px;color:#1f2937;">${remain}件</b>`
          + '</div>',
      )
    }
    if (!rows.length) rows.push('<div style="color:#909399;">当日无在库批次</div>')
    return `<div style="min-width:180px;">`
      + `<div style="font-weight:600;color:#1f2937;padding-bottom:5px;margin-bottom:5px;border-bottom:1px solid #eef1f6;">`
      + `${point.date} · 合计 <b style="color:#2563eb;">${point.total}</b> 件</div>`
      + rows.join('')
      + '</div>'
  }

  return {
    animation: true,
    animationDuration: 300,
    animationDurationUpdate: 200,
    grid: { left: 54, right: 28, top: 46, bottom: 32, containLabel: false },
    tooltip: {
      trigger: 'axis',
      confine: true,
      backgroundColor: 'rgba(255, 255, 255, 0.98)',
      borderColor: '#dcdfe6',
      borderWidth: 1,
      padding: [8, 10],
      textStyle: { color: '#303133', fontSize: 12 },
      extraCssText: 'box-shadow:0 4px 14px rgba(15,23,42,0.12);border-radius:6px;',
      axisPointer: { type: 'line', lineStyle: { color: '#93c5fd', width: 1, type: 'dashed' } },
      formatter: tooltipFormatter,
    },
    legend: {
      type: 'scroll',
      orient: 'vertical',
      right: 14,
      top: 14,
      data: legendData,
      backgroundColor: 'rgba(255, 255, 255, 0.96)',
      borderColor: '#e4e7ed',
      borderWidth: 1,
      borderRadius: 8,
      padding: [8, 10],
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 8,
      icon: 'roundRect',
      textStyle: { fontSize: 11, color: '#303133' },
      formatter: (name: string) => (name.length > 12 ? `${name.slice(0, 11)}…` : name),
      pageIconColor: '#2563eb',
      pageIconInactiveColor: '#c0c4cc',
      pageTextStyle: { color: '#606266', fontSize: 10 },
      selectedMode: false,
      z: 10,
      shadowBlur: 12,
      shadowColor: 'rgba(15, 23, 42, 0.12)',
      shadowOffsetY: 2,
    },
    xAxis: {
      type: 'category',
      data: dates,
      boundaryGap: false,
      axisLine: { lineStyle: { color: '#dcdfe6' } },
      axisTick: { show: false },
      axisLabel: {
        color: '#909399',
        fontSize: 11,
        margin: 10,
        hideOverlap: true,
        formatter: (value: string) => value.slice(5),
      },
    },
    yAxis: {
      type: 'value',
      splitLine: { lineStyle: { color: '#f0f2f5' } },
      axisLabel: { color: '#909399', fontSize: 11 },
      axisLine: { show: false },
      axisTick: { show: false },
    },
    series: seriesList,
  } as EChartsOption
}

function renderChart() {
  const data = forecast.value
  const el = chartEl.value
  if (!forecastVisible.value || !data || !el) return
  const option = buildChartOption(data)
  if (!option) return
  if (!chartInstance || chartInstance.isDisposed()) {
    chartInstance = echarts.init(el)
  }
  chartInstance.setOption(option, true)
  chartInstance.resize()
  if (!chartObserver) {
    chartObserver = new ResizeObserver(() => {
      if (chartInstance && !chartInstance.isDisposed()) chartInstance.resize()
    })
    chartObserver.observe(el)
  }
}

watch([forecast, forecastVisible], async () => {
  if (!forecastVisible.value || !forecast.value) return
  await nextTick()
  renderChart()
})

onBeforeUnmount(disposeChart)

onMounted(loadAnalysis)
</script>

<template>
  <div class="analysis-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <div class="hero-card">
      <div class="card-grid">
        <div v-for="card in cards" :key="card.label" class="metric-card">
          <div class="metric-label">{{ card.label }}</div>
          <div class="metric-value">{{ card.value }}</div>
          <div class="metric-hint">{{ card.hint }}</div>
        </div>
      </div>
      <p class="rule-text">{{ ruleText }}</p>
    </div>

    <div class="category-grid">
      <button
        v-for="item in categories"
        :key="item.key"
        type="button"
        class="category-card"
        :class="{ active: category === item.key && !ignoredView }"
        @click="selectCategory(item.key)"
      >
        <span class="category-label">{{ item.label }} ({{ item.count }})</span>
      </button>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="search"
          placeholder="搜索产品名称 / SellerSKU / ASIN / 账号"
          clearable
          class="search-input"
          @keyup.enter="handleSearch"
          @clear="handleSearch"
        />
        <el-button @click="handleSearch">查询</el-button>
        <el-button :type="!ignoredView ? 'primary' : 'default'" :plain="ignoredView" @click="ignoredView && toggleIgnoredView()">
          忽略
        </el-button>
        <el-button :type="ignoredView ? 'primary' : 'default'" :plain="!ignoredView" @click="!ignoredView && toggleIgnoredView()">
          已忽略 ({{ ignoredCount }})
        </el-button>
      </div>
      <div class="toolbar-right">
        <el-button @click="handleRefresh">刷新</el-button>
      </div>
    </div>

    <el-table :data="rows" size="small" border class="analysis-table" header-cell-class-name="analysis-th" empty-text=" ">
      <el-table-column label="紧急度" width="170" fixed="left">
        <template #default="{ row }">
          <div class="urgency-cell">
            <el-tag size="small" :type="urgencyTagType(row.urgency)" effect="light">{{ row.urgency }}</el-tag>
            <span v-if="row.extraTag" class="extra-tag">{{ row.extraTag }}</span>
          </div>
        </template>
      </el-table-column>

      <el-table-column prop="productName" label="产品名称" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.productName">{{ row.productName }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="sellerSku" label="SellerSKU" min-width="220" show-overflow-tooltip />
      <el-table-column prop="asin" label="ASIN" width="112" />
      <el-table-column prop="siteCode" label="账号" width="76" />

      <el-table-column prop="inStock" label="在库" width="76" align="right">
        <template #default="{ row }">
          <span :class="{ 'stockout-num': row.inStock === 0 }">{{ row.inStock }}</span>
        </template>
      </el-table-column>

      <el-table-column prop="inTransit" label="在途" width="76" align="right" />

      <el-table-column prop="dailySales" label="日均销" width="84" align="right">
        <template #default="{ row }">{{ Number(row.dailySales).toFixed(2) }}</template>
      </el-table-column>

      <el-table-column prop="stockoutDate" label="预计断货日" width="112">
        <template #default="{ row }">
          <span v-if="row.stockoutDate">{{ row.stockoutDate }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="stockoutCountdown" label="断货倒计时" width="92" align="right">
        <template #default="{ row }">
          <span v-if="row.stockoutCountdown !== null">
            {{ row.stockoutCountdown }}<span class="unit">天</span>
          </span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="inTransitDays" label="在途天数" width="86" align="right">
        <template #default="{ row }">
          <span v-if="row.inTransitDays !== null">{{ row.inTransitDays }}<span class="unit">天</span></span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="windowText" label="备货时间窗" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span :class="{ 'late-text': row.windowText?.includes('来不及') }">{{ row.windowText }}</span>
        </template>
      </el-table-column>

      <el-table-column prop="daysToLatest" label="距最迟备货" width="100" align="right">
        <template #default="{ row }">
          <span v-if="row.daysToLatest !== null" :class="{ 'late-text': row.daysToLatest < 0 }">
            {{ row.daysToLatest > 0 ? `+${row.daysToLatest}` : row.daysToLatest }}
          </span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="安全垫" width="90" align="right">
        <template #default="{ row }">
          <span v-if="Number(row.dailySales) > 0">≤{{ row.safetyCap }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="不可避免窗口" min-width="160">
        <template #default="{ row }">
          <div v-if="row.shortageDays !== null" class="window-cell">
            <div>{{ row.stockoutDate }}起共{{ row.shortageDays }}天</div>
            <el-tag size="small" :type="row.avoidable === false ? 'danger' : 'success'" effect="plain">
              {{ row.avoidable === false ? '无法避免' : '可避免' }}
            </el-tag>
          </div>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="建议发货量" width="98" align="right">
        <template #default="{ row }">
          <span v-if="Number(row.dailySales) > 0" class="suggest-qty">{{ row.suggestShipQty }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
          <div class="op-links">
            <el-button link type="primary" size="small" @click="openForecast(row)">查看预测</el-button>
            <el-button
              v-if="canWrite"
              link
              :type="ignoredView ? 'success' : 'info'"
              size="small"
              @click="handleIgnore(row, !ignoredView)"
            >
              {{ ignoredView ? '恢复' : '忽略' }}
            </el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>

    <div v-if="!loading && !rows.length" class="empty-hint">
      {{ ignoredView ? '暂无已忽略的 SKU' : '当前分类下暂无数据，请切换分类或先在「库存列表」导入库存数据' }}
    </div>

    <el-dialog
      v-model="forecastVisible"
      :title="forecastTitle"
      width="1180px"
      top="4vh"
      class="forecast-dialog"
      destroy-on-close
      @closed="clearTestState"
    >
      <div v-loading="forecastLoading" class="forecast-body">
        <el-alert v-if="forecastError" :title="`加载失败：${forecastError}`" type="error" show-icon :closable="false" />

        <template v-if="forecast">
          <div class="fc-headline">
            <span><em>SellerSKU</em> {{ forecast.summary.sellerSku }}</span>
            <span class="sep">|</span>
            <span><em>ASIN</em> {{ forecast.summary.asin }}</span>
            <span class="sep">|</span>
            <span><em>账号</em> {{ forecast.summary.siteCode }}</span>
            <span class="sep">|</span>
            <span><em>当前在库</em> <b>{{ forecast.summary.inStock }}</b> 件</span>
          </div>

          <div class="fc-metrics">
            <div class="fc-metric">
              <span class="fc-metric-label">在途合计</span>
              <span class="fc-metric-value">{{ forecast.summary.inTransitTotal }}<i>件</i></span>
            </div>
            <div class="fc-metric">
              <span class="fc-metric-label">
                月销(使用值)
                <el-tag v-if="forecast.summary.monthlySalesManual" size="small" type="warning" effect="plain">手动</el-tag>
                <el-tag v-else size="small" type="info" effect="plain">近30天</el-tag>
              </span>
              <span class="fc-metric-value">{{ forecast.summary.monthlySalesUsed }}<i>件</i></span>
            </div>
            <div class="fc-metric">
              <span class="fc-metric-label">近30天销量</span>
              <span class="fc-metric-value">{{ forecast.summary.sales30d }}<i>件</i></span>
            </div>
            <div class="fc-metric">
              <span class="fc-metric-label">预计售罄</span>
              <span class="fc-metric-value" :class="{ 'danger-text': forecast.summary.stockoutDate }">
                {{ forecast.summary.stockoutDate || '预测期内不断货' }}
              </span>
            </div>
            <div class="fc-metric">
              <span class="fc-metric-label">在途时长（海运／空运）</span>
              <div class="fc-transit-row">
                <i class="fc-transit-dot sea"></i>
                <b>海运 {{ transitText(forecast.transit_days.sea) }}</b>
                <em v-if="transitBreakdown('sea')">{{ transitBreakdown('sea') }}</em>
              </div>
              <div class="fc-transit-row">
                <i class="fc-transit-dot air"></i>
                <b>空运 {{ transitText(forecast.transit_days.air) }}</b>
                <em v-if="transitBreakdown('air')">{{ transitBreakdown('air') }}</em>
              </div>
            </div>
          </div>

          <div class="fc-controls">
            <span class="fc-ctrl-label">月销</span>
            <el-input-number v-model="forecastMonthly" :min="0" :step="10" :controls="false" size="small" class="monthly-input" placeholder="默认近30天" />
            <span class="fc-ctrl-label">预测天数</span>
            <el-input-number v-model="forecastDays" :min="7" :max="730" :step="30" :controls="false" size="small" class="days-input" />
            <span class="fc-ctrl-unit">天</span>
            <el-button size="small" type="primary" @click="recalc">重新测算</el-button>
            <el-button size="small" @click="resetMonthly">恢复默认月销</el-button>
            <el-button size="small" type="primary" plain @click="openTestForm">＋ 新增测试货件</el-button>
            <span class="fc-daily-hint">日均销 {{ Number(forecast.summary.dailySales).toFixed(2) }} 件／天</span>
          </div>

          <div v-if="testFormVisible" class="fc-test-form">
            <span class="fc-test-hint">测试货件：仅本次窗口内显示，关闭后消失</span>
            <el-input-number v-model="testForm.quantity" :min="1" :step="10" :controls="false" size="small" class="test-qty" />
            <el-date-picker v-model="testForm.shipDate" type="date" value-format="YYYY-MM-DD" size="small" class="test-date" placeholder="发运日" />
            <el-select v-model="testForm.transportMode" size="small" class="test-mode" @change="onTestModeChange">
              <el-option label="海运" value="海运" />
              <el-option label="空运" value="空运" />
            </el-select>
            <el-input-number v-model="testForm.transitDays" :min="0" :step="1" :controls="false" size="small" class="test-days" />
            <span class="fc-ctrl-unit">天</span>
            <el-date-picker v-model="testForm.arrivalDate" type="date" value-format="YYYY-MM-DD" size="small" class="test-date" placeholder="到货日(可选)" />
            <el-button size="small" type="primary" @click="confirmTestForm">添加</el-button>
            <el-button size="small" @click="cancelTestForm">取消</el-button>
          </div>

          <div class="fc-alerts">
            <el-alert
              v-for="(item, idx) in forecast.alerts"
              :key="idx"
              :title="item.text"
              :type="item.level"
              show-icon
              :closable="false"
              class="fc-alert-item"
            />
          </div>

          <div v-if="forecast && forecast.series && forecast.series.length" class="fc-chart-wrap">
            <div class="fc-chart-title">库存(件)</div>
            <div ref="chartEl" class="fc-chart"></div>
          </div>

          <el-table :data="forecast.batches" size="small" border class="batch-table" max-height="260">
            <el-table-column prop="name" label="批次" min-width="170" show-overflow-tooltip />
            <el-table-column prop="quantity" label="数量" width="80" align="right" />
            <el-table-column label="发运日" width="104">
              <template #default="{ row }">{{ row.shipDate || '—' }}</template>
            </el-table-column>
            <el-table-column label="运输方式" width="88">
              <template #default="{ row }">{{ row.transportMode || '—' }}</template>
            </el-table-column>
            <el-table-column label="在途天数" width="86" align="right">
              <template #default="{ row }">
                <span v-if="row.transitDays !== null">{{ row.transitDays }}天</span>
                <span v-else class="cell-empty">—</span>
              </template>
            </el-table-column>
            <el-table-column label="到货日" width="104">
              <template #default="{ row }">{{ row.arrivalDate || '—' }}</template>
            </el-table-column>
            <el-table-column label="预计耗尽" min-width="170">
              <template #default="{ row }">
                <span v-if="row.depleteDate">
                  {{ row.depleteDate }}<span v-if="row.daysAfterArrival !== null" class="deplete-hint">（到后{{ row.daysAfterArrival }}天）</span>
                </span>
                <span v-else class="cell-empty">—</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="88">
              <template #default="{ row }">
                <el-tag size="small" :type="batchStatusType(row.status)" effect="light">{{ row.status }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="130" fixed="right">
              <template #default="{ row }">
                <template v-if="row.source === '测试货件'">
                  <el-button link type="primary" size="small" @click="editTestQty(row)">改数量</el-button>
                  <el-button link type="danger" size="small" @click="removeTestBatch(row)">删除</el-button>
                </template>
                <span v-else class="cell-empty">—</span>
              </template>
            </el-table-column>
          </el-table>
        </template>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.analysis-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border-radius: 8px;
  padding: 16px;
}

.hero-card {
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fafbfc;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px;
}

.metric-card {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.metric-label {
  font-size: 13px;
  color: #606266;
}

.metric-value {
  font-size: 22px;
  font-weight: 700;
  color: #1f2733;
}

.metric-hint {
  font-size: 12px;
  color: #a8abb2;
}

.rule-text {
  margin: 0;
  font-size: 12px;
  line-height: 1.8;
  color: #606266;
}

/* 六个分类按钮放一排（窄屏自动回退为 3 列 × 2 行） */
.category-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
}

.category-card {
  text-align: left;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background: #fff;
  padding: 10px 12px;
  cursor: pointer;
  transition: all 0.15s;
  font-size: 13px;
  color: #303133;
  min-width: 0;
}

@media (max-width: 1400px) {
  .category-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

.category-card:hover {
  border-color: #2f6fed;
  color: #2f6fed;
}

.category-card.active {
  border-color: #2f6fed;
  background: #f0f5ff;
  color: #2f6fed;
  font-weight: 600;
}

.category-label {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.search-input {
  width: 280px;
}

.urgency-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.extra-tag {
  font-size: 12px;
  color: #e6a23c;
}

.cell-empty {
  color: #c0c4cc;
}

.unit {
  margin-left: 2px;
  font-size: 11px;
  color: #909399;
}

.stockout-num {
  color: #f56c6c;
  font-weight: 600;
}

.late-text {
  color: #f56c6c;
}

.suggest-qty {
  font-weight: 600;
  color: #2f6fed;
}

.window-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
  line-height: 1.4;
}

.op-links {
  display: flex;
  gap: 8px;
}

.empty-hint {
  text-align: center;
  font-size: 13px;
  color: #909399;
  padding: 16px 0;
}

/* ===== 库存情况预警弹窗 ===== */
.forecast-body {
  min-height: 240px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.fc-headline {
  font-size: 13px;
  color: #303133;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.fc-headline em {
  font-style: normal;
  color: #909399;
  margin-right: 4px;
}

.fc-headline b {
  color: #2f6fed;
  font-size: 15px;
}

.fc-headline .sep {
  color: #dcdfe6;
}

.fc-metrics {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
}

.fc-metric {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  background: #fafbfc;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.fc-metric-label {
  font-size: 12px;
  color: #909399;
  display: flex;
  align-items: center;
  gap: 6px;
}

.fc-metric-value {
  font-size: 20px;
  font-weight: 700;
  color: #1f2733;
  line-height: 1.2;
}

.fc-metric-value.small {
  font-size: 15px;
}

.fc-metric-value i {
  font-style: normal;
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 3px;
}

.fc-transit-row {
  display: flex;
  align-items: baseline;
  gap: 6px;
  font-size: 13px;
  color: #1f2733;
  line-height: 1.5;
  flex-wrap: wrap;
}

.fc-transit-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
  flex: none;
  align-self: center;
}

.fc-transit-dot.sea {
  background: #2563eb;
}

.fc-transit-dot.air {
  background: #f59e0b;
}

.fc-transit-row b {
  font-weight: 700;
  font-size: 14px;
  color: #1f2733;
}

.fc-transit-row em {
  font-style: normal;
  font-size: 11px;
  color: #909399;
}

.danger-text {
  color: #f56c6c;
}

.fc-controls {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 8px 12px;
  background: #fff;
}

.fc-ctrl-label {
  font-size: 13px;
  color: #606266;
}

.fc-ctrl-unit {
  font-size: 13px;
  color: #606266;
  margin-right: 6px;
}

.monthly-input {
  width: 96px;
}

.days-input {
  width: 86px;
}

.fc-daily-hint {
  font-size: 12px;
  color: #909399;
  margin-left: auto;
}

.fc-alerts {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.fc-alert-item {
  padding: 8px 12px;
}

.fc-chart-wrap {
  position: relative;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 10px 12px 8px;
  background: #fff;
}

.fc-chart-title {
  font-size: 12px;
  color: #909399;
  margin-bottom: 4px;
}

.fc-chart {
  width: 100%;
  height: 340px;
  display: block;
  cursor: crosshair;
}

.fc-test-form {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  border: 1px dashed #93c5fd;
  border-radius: 6px;
  padding: 8px 12px;
  background: #f5f9ff;
}

.fc-test-hint {
  font-size: 12px;
  color: #2563eb;
  font-weight: 600;
  margin-right: 4px;
}

.test-qty {
  width: 84px;
}

.test-days {
  width: 70px;
}

.test-date {
  width: 138px !important;
}

.test-mode {
  width: 88px;
}

.batch-table {
  margin-top: 2px;
}

.deplete-hint {
  color: #909399;
  font-size: 12px;
}
</style>
