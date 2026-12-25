<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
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
  clearChartHover()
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
  clearChartHover()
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
const CHART = { w: 960, h: 340, padL: 56, padR: 20, padT: 26, padB: 40 }

function niceCeil(value: number): number {
  if (value <= 0) return 10
  const mag = Math.pow(10, Math.floor(Math.log10(value)))
  const norm = value / mag
  const nice = norm <= 1 ? 1 : norm <= 2 ? 2 : norm <= 2.5 ? 2.5 : norm <= 5 ? 5 : 10
  const raw = nice * mag
  return raw <= 50 ? Math.ceil(raw / 5) * 5 : raw
}

const hoverIndex = ref<number | null>(null)
const hoverLayer = ref<number | null>(null)
const pinnedLayer = ref<number | null>(null)
const activeLayer = computed(() => pinnedLayer.value ?? hoverLayer.value)

function clearChartHover() {
  hoverIndex.value = null
  hoverLayer.value = null
  pinnedLayer.value = null
}

function onLegendEnter(index: number) {
  pinnedLayer.value = index
}

function onLegendLeave() {
  pinnedLayer.value = null
}

function onChartMove(event: MouseEvent) {
  const c = forecastChart.value
  const data = forecast.value
  if (!c || !data) return
  const el = event.currentTarget as SVGSVGElement
  const rect = el.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const scale = Math.min(rect.width / c.w, rect.height / c.h) || 1
  const offX = (rect.width - c.w * scale) / 2
  const offY = (rect.height - c.h * scale) / 2
  const x = (event.clientX - rect.left - offX) / scale
  const y = (event.clientY - rect.top - offY) / scale
  if (x < c.padL || x > c.w - c.padR || y < c.padT || y > c.baseY) {
    hoverIndex.value = null
    hoverLayer.value = null
    return
  }
  const i = Math.max(0, Math.min(c.n - 1, Math.round((x - c.padL) / (c.plotW / c.maxDays))))
  hoverIndex.value = i
  if (pinnedLayer.value !== null) return
  const point = data.series[i]
  const value = c.yMax * (1 - (y - c.padT) / c.plotH)
  let cum = 0
  let layer: number | null = null
  for (let j = 0; j < point.remaining.length; j++) {
    const next = cum + (point.remaining[j] ?? 0)
    if (next > cum && value <= next && value >= cum) {
      layer = j
      break
    }
    cum = next
  }
  hoverLayer.value = layer
}

function onChartLeave() {
  hoverIndex.value = null
  hoverLayer.value = null
}

function layerOpacity(index: number): number {
  const active = activeLayer.value
  if (active === null) return 0.92
  return active === index ? 1 : 0.14
}

const forecastChart = computed(() => {
  const data = forecast.value
  if (!data || !data.series || !data.series.length) return null
  const series = data.series
  const n = series.length
  const maxDays = Math.max(1, n - 1)
  const batchCount = data.batches.length
  const maxTotal = series.reduce((m, p) => Math.max(m, p.total), 0)
  const yMax = niceCeil(Math.max(maxTotal, 10))
  const plotW = CHART.w - CHART.padL - CHART.padR
  const plotH = CHART.h - CHART.padT - CHART.padB
  const xFor = (i: number) => CHART.padL + (plotW * i) / maxDays
  const yFor = (v: number) => CHART.padT + plotH * (1 - v / yMax)
  const baseY = yFor(0)

  const layers = []
  for (let j = 0; j < batchCount; j++) {
    const top: string[] = []
    const bottom: string[] = []
    for (let i = 0; i < n; i++) {
      let cumTop = 0
      for (let k = 0; k <= j; k++) cumTop += series[i].remaining[k] ?? 0
      const cumBottom = cumTop - (series[i].remaining[j] ?? 0)
      top.push(`${xFor(i).toFixed(1)},${yFor(cumTop).toFixed(1)}`)
      bottom.unshift(`${xFor(i).toFixed(1)},${yFor(cumBottom).toFixed(1)}`)
    }
    layers.push({
      index: j,
      name: data.batches[j].name,
      color: LAYER_COLORS[j % LAYER_COLORS.length],
      points: [...top, ...bottom].join(' '),
    })
  }

  const totalLine = series.map((p, i) => `${xFor(i).toFixed(1)},${yFor(p.total).toFixed(1)}`).join(' ')

  let stockoutX: number | null = null
  let stockoutEndX: number | null = null
  const stockoutIdx = series.findIndex((p) => p.total <= 0)
  if (stockoutIdx >= 0) {
    stockoutX = xFor(stockoutIdx)
    let endIdx = n - 1
    for (let i = stockoutIdx + 1; i < n; i++) {
      if (series[i].total > 0) {
        endIdx = i
        break
      }
    }
    stockoutEndX = xFor(endIdx)
  }

  const dateIndex = (date: string) => series.findIndex((p) => p.date >= date)
  const ageLines: { x: number; label: string; date: string }[] = []
  data.batches.forEach((b) => {
    if (!b.age90Date || b.remainingAtAge90 === null || b.remainingAtAge90 <= 0) return
    const i = dateIndex(b.age90Date)
    if (i >= 0 && i < n) ageLines.push({ x: xFor(i), label: `库龄90天`, date: b.age90Date })
  })

  const dotIdx = new Set<number>()
  if (series[0].total > 0) dotIdx.add(0)
  data.batches.forEach((b) => {
    if (!b.arrivalDate) return
    const i = dateIndex(b.arrivalDate)
    if (i >= 0 && i < n && series[i].total > 0) dotIdx.add(i)
  })
  const rev = [...series].reverse()
  const lastPositive = rev.findIndex((p) => p.total > 0)
  if (lastPositive >= 0) dotIdx.add(n - 1 - lastPositive)
  const dots = [...dotIdx]
    .sort((a, b) => a - b)
    .slice(0, 8)
    .map((i) => ({ x: xFor(i), y: yFor(series[i].total), text: `合计${series[i].total}` }))

  const yTicks: { y: number; label: string }[] = []
  const stepCount = 5
  for (let k = 0; k <= stepCount; k++) {
    const v = Math.round((yMax * k) / stepCount)
    yTicks.push({ y: yFor(v), label: String(v) })
  }

  const xTicks: { x: number; label: string }[] = []
  const xTickCount = 6
  for (let k = 0; k <= xTickCount; k++) {
    const i = Math.round((maxDays * k) / xTickCount)
    xTicks.push({ x: xFor(i), label: series[i].date.slice(5) })
  }

  return {
    w: CHART.w,
    h: CHART.h,
    padL: CHART.padL,
    padR: CHART.padR,
    padT: CHART.padT,
    padB: CHART.padB,
    plotW,
    plotH,
    maxDays,
    n,
    yMax,
    xFor,
    yFor,
    baseY,
    layers,
    totalLine,
    stockoutX,
    stockoutEndX,
    ageLines,
    dots,
    yTicks,
    xTicks,
  }
})

const hoverInfo = computed(() => {
  const c = forecastChart.value
  const data = forecast.value
  const i = hoverIndex.value
  if (!c || !data || i === null || i < 0 || i >= c.n) return null
  const point = data.series[i]
  let cum = 0
  const rows = data.batches.map((b, j) => {
    const remain = point.remaining[j] ?? 0
    const bottom = cum
    cum += remain
    return {
      index: j,
      name: b.name,
      color: LAYER_COLORS[j % LAYER_COLORS.length],
      remain,
      bottom,
      top: cum,
      active: activeLayer.value === j,
    }
  })
  const x = c.xFor(i)
  const y = c.yFor(point.total)
  const style: Record<string, string> = x > c.w * 0.62
    ? { right: `${(100 - (x / c.w) * 100).toFixed(2)}%`, marginRight: '12px', top: '42px' }
    : { left: `${((x / c.w) * 100).toFixed(2)}%`, marginLeft: '12px', top: '42px' }
  return {
    date: point.date,
    total: point.total,
    rows,
    x,
    y,
    style,
  }
})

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

          <div v-if="forecastChart" class="fc-chart-wrap">
            <div class="fc-chart-title">库存(件)</div>
            <svg
              :viewBox="`0 0 ${forecastChart.w} ${forecastChart.h}`"
              class="fc-chart"
              preserveAspectRatio="xMidYMid meet"
              @mousemove="onChartMove"
              @mouseleave="onChartLeave"
            >
              <g v-for="tick in forecastChart.yTicks" :key="`y${tick.label}`">
                <line :x1="forecastChart.padL" :x2="forecastChart.w - forecastChart.padR" :y1="tick.y" :y2="tick.y" class="grid-line" />
                <text :x="forecastChart.padL - 8" :y="tick.y + 4" class="axis-text" text-anchor="end">{{ tick.label }}</text>
              </g>
              <line :x1="forecastChart.padL" :x2="forecastChart.w - forecastChart.padR" :y1="forecastChart.baseY" :y2="forecastChart.baseY" class="axis-line" />

              <rect
                v-if="forecastChart.stockoutX !== null"
                :x="forecastChart.stockoutX"
                :y="forecastChart.padT"
                :width="Math.max(2, (forecastChart.stockoutEndX ?? forecastChart.w - forecastChart.padR) - forecastChart.stockoutX)"
                :height="Math.max(0, forecastChart.baseY - forecastChart.padT)"
                class="stockout-band"
              />

              <defs>
                <linearGradient
                  v-for="layer in forecastChart.layers"
                  :id="`fc-grad-${layer.index}`"
                  :key="`grad${layer.index}`"
                  x1="0"
                  y1="0"
                  x2="0"
                  y2="1"
                >
                  <stop offset="0%" :stop-color="layer.color" stop-opacity="1" />
                  <stop offset="100%" :stop-color="layer.color" stop-opacity="0.72" />
                </linearGradient>
              </defs>

              <polygon
                v-for="layer in forecastChart.layers"
                :key="layer.name"
                :points="layer.points"
                :fill="`url(#fc-grad-${layer.index})`"
                :opacity="layerOpacity(layer.index)"
                shape-rendering="geometricPrecision"
                class="layer-poly"
              />

              <polyline :points="forecastChart.totalLine" class="total-line" />

              <template v-if="forecastChart.stockoutX !== null">
                <line :x1="forecastChart.stockoutX" :x2="forecastChart.stockoutX" :y1="forecastChart.padT" :y2="forecastChart.baseY" class="stockout-line" />
                <text :x="forecastChart.stockoutX + 4" :y="forecastChart.baseY - 8" class="stockout-text">断货</text>
              </template>

              <g v-for="(line, i) in forecastChart.ageLines" :key="`age${i}`">
                <line :x1="line.x" :x2="line.x" :y1="forecastChart.padT" :y2="forecastChart.baseY" class="age-line" />
                <text :x="line.x + 4" :y="forecastChart.padT + 12" class="age-text">{{ line.label }}({{ line.date.slice(5) }})</text>
              </g>

              <g v-for="(dot, i) in forecastChart.dots" :key="`dot${i}`">
                <circle :cx="dot.x" :cy="dot.y" r="4" class="dot" />
                <text :x="dot.x" :y="Math.max(forecastChart.padT + 8, dot.y - 8)" class="dot-text" text-anchor="middle">{{ dot.text }}</text>
              </g>

              <template v-if="hoverInfo">
                <line :x1="hoverInfo.x" :x2="hoverInfo.x" :y1="forecastChart.padT" :y2="forecastChart.baseY" class="hover-line" />
                <circle :cx="hoverInfo.x" :cy="hoverInfo.y" r="5" class="hover-dot" />
              </template>

              <g v-for="tick in forecastChart.xTicks" :key="`x${tick.label}`">
                <text :x="tick.x" :y="forecastChart.h - 12" class="axis-text" text-anchor="middle">{{ tick.label }}</text>
              </g>
            </svg>

            <div v-if="hoverInfo" class="fc-tooltip" :style="hoverInfo.style">
              <div class="fc-tooltip-head">{{ hoverInfo.date }} · 合计 <b>{{ hoverInfo.total }}</b> 件</div>
              <div
                v-for="row in hoverInfo.rows"
                :key="`tip${row.index}`"
                class="fc-tooltip-row"
                :class="{ active: row.active, dim: activeLayer !== null && !row.active }"
                @mouseenter="onLegendEnter(row.index)"
                @mouseleave="onLegendLeave"
              >
                <i :style="{ background: row.color }"></i>
                <span class="fc-tooltip-name">{{ row.name }}</span>
                <b>{{ row.remain }}件</b>
              </div>
            </div>

            <div class="fc-legend">
              <span
                v-for="layer in forecastChart.layers"
                :key="`lg${layer.name}`"
                class="legend-item"
                :class="{ active: activeLayer === layer.index, dim: activeLayer !== null && activeLayer !== layer.index }"
                @mouseenter="onLegendEnter(layer.index)"
                @mouseleave="onLegendLeave"
              >
                <i :style="{ background: layer.color }"></i>{{ layer.name }}
              </span>
              <span class="legend-item"><i class="total-swatch"></i>合计</span>
            </div>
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
  aspect-ratio: 960 / 340;
  height: auto;
  display: block;
  cursor: crosshair;
}

.grid-line {
  stroke: #eef1f6;
  stroke-width: 1;
}

.axis-line {
  stroke: #c0c4cc;
  stroke-width: 1;
}

.axis-text {
  font-size: 11px;
  fill: #606266;
}

.layer-poly {
  stroke: none;
  stroke-linejoin: round;
}

.total-line {
  fill: none;
  stroke: #111827;
  stroke-width: 1.8;
  stroke-linejoin: round;
  stroke-linecap: round;
  shape-rendering: geometricPrecision;
  pointer-events: none;
}

.stockout-band {
  fill: #fde4e4;
  opacity: 0.75;
  pointer-events: none;
}

.stockout-line {
  stroke: #f5222d;
  stroke-width: 2;
  stroke-dasharray: 6 4;
  pointer-events: none;
}

.stockout-text {
  font-size: 13px;
  fill: #e11d48;
  font-weight: 700;
  pointer-events: none;
}

.age-line {
  stroke: #f59e0b;
  stroke-width: 1.6;
  stroke-dasharray: 5 3;
  pointer-events: none;
}

.age-text {
  font-size: 11px;
  fill: #d97706;
  font-weight: 600;
  pointer-events: none;
}

.dot {
  fill: #1f2733;
  stroke: #ffffff;
  stroke-width: 1.6;
  pointer-events: none;
}

.dot-text {
  font-size: 10px;
  fill: #303133;
  font-weight: 600;
  pointer-events: none;
}

.hover-line {
  stroke: #2563eb;
  stroke-width: 1.2;
  stroke-dasharray: 3 3;
  pointer-events: none;
}

.hover-dot {
  fill: #2563eb;
  stroke: #ffffff;
  stroke-width: 2;
  pointer-events: none;
}

.fc-tooltip {
  position: absolute;
  z-index: 5;
  min-width: 196px;
  max-width: 280px;
  background: rgba(255, 255, 255, 0.97);
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.12);
  padding: 8px 10px;
  font-size: 12px;
  color: #303133;
  pointer-events: auto;
}

.fc-tooltip-head {
  font-weight: 600;
  color: #1f2733;
  padding-bottom: 5px;
  margin-bottom: 5px;
  border-bottom: 1px solid #eef1f6;
}

.fc-tooltip-head b {
  color: #2563eb;
}

.fc-tooltip-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 4px;
  border-radius: 4px;
  line-height: 1.6;
  cursor: default;
}

.fc-tooltip-row i {
  width: 9px;
  height: 9px;
  border-radius: 2px;
  flex: none;
}

.fc-tooltip-name {
  flex: 1;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fc-tooltip-row b {
  font-weight: 600;
  color: #1f2733;
}

.fc-tooltip-row.active {
  background: #eef4ff;
}

.fc-tooltip-row.active .fc-tooltip-name {
  font-weight: 700;
  color: #1f2733;
}

.fc-tooltip-row.dim {
  opacity: 0.35;
}

.fc-legend {
  display: flex;
  align-items: center;
  gap: 8px 14px;
  flex-wrap: wrap;
  margin-top: 8px;
  font-size: 12px;
  color: #303133;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 4px;
  border-radius: 4px;
  cursor: default;
  transition: opacity 0.15s ease, background 0.15s ease;
}

.legend-item i {
  width: 12px;
  height: 12px;
  border-radius: 3px;
  display: inline-block;
  box-shadow: 0 0 0 1px rgba(15, 23, 42, 0.06) inset;
}

.legend-item.active {
  background: #eef4ff;
  color: #1f2733;
  font-weight: 700;
}

.legend-item.dim {
  opacity: 0.35;
}

.total-swatch {
  background: #111827;
  height: 2px !important;
  border-radius: 0 !important;
  width: 16px !important;
  box-shadow: none !important;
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
