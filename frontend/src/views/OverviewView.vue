<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchOperations } from '@/api/basic'
import { fetchInventoryKpiByOperation, fetchInventoryKpiByRegion } from '@/api/inventory'
import { fetchOrderOverview, fetchOrderPareto, fetchWeekRatioProducts, fetchWeekRatioSummary } from '@/api/order'
import type { InventoryKpi, InventoryKpiRow, OrderOverview, OrderPareto, WeekRatioSummary, WeekRatioTable } from '@/types/business'
import { getParetoCache, paretoCacheKey, setParetoCache } from '@/utils/paretoCache'
import { clearWeekRatioCache, getWeekRatioCache, setWeekRatioCache, weekRatioCacheKey } from '@/utils/weekRatioCache'
import {
  clearInventoryKpiCache,
  getInventoryKpiCache,
  inventoryKpiCacheKey,
  setInventoryKpiCache,
} from '@/utils/inventoryKpiCache'

interface Card {
  key: string
  label: string
  hint: string
  view: string
  metric?: string
  value: number
}

interface Section {
  key: string
  label: string
  cards: Card[]
}

const router = useRouter()
const loading = ref(false)
const loaded = ref(false)
const errorMessage = ref('')

const orderOverview = ref<OrderOverview | null>(null)

// ----------------------------- 产品帕累托（异步加载 + 缓存） -----------------------------
function formatMonth(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 当前选中的月份（YYYY-MM），默认上一个月 */
const paretoDefaultNow = new Date()
const paretoMonth = ref(formatMonth(new Date(paretoDefaultNow.getFullYear(), paretoDefaultNow.getMonth() - 1, 1)))
const pareto = ref<OrderPareto | null>(null)
const paretoLoading = ref(false)
const paretoError = ref('')

/** 月份下拉选项：从库内最新订单月与上月中的较新者往前推 12 个月（保证默认上月一定有选项） */
const paretoMonthOptions = computed(() => {
  const now = new Date()
  const prevMonth = new Date(now.getFullYear(), now.getMonth() - 1, 1)
  const latest = orderOverview.value?.latest_day
  const latestDate = latest ? new Date(`${latest}T00:00:00`) : prevMonth
  const base = latestDate.getTime() > prevMonth.getTime() ? latestDate : prevMonth
  const options: { value: string; label: string }[] = []
  for (let i = 0; i < 12; i++) {
    const d = new Date(base.getFullYear(), base.getMonth() - i, 1)
    const value = formatMonth(d)
    options.push({ value, label: `${d.getFullYear()}年${String(d.getMonth() + 1).padStart(2, '0')}月` })
  }
  return options
})

/** 月份 → 该月首尾日期 */
function monthRange(month: string): [string, string] | null {
  const match = /^(\d{4})-(\d{2})$/.exec(month || '')
  if (!match) return null
  const year = Number(match[1])
  const m = Number(match[2])
  if (!year || !m || m < 1 || m > 12) return null
  const start = `${month}-01`
  const lastDay = new Date(year, m, 0).getDate()
  return [start, `${month}-${String(lastDay).padStart(2, '0')}`]
}

/** 加载产品帕累托：命中客户端缓存直接展示，否则请求后端（后端同样有缓存）并写入缓存 */
async function loadPareto(force = false) {
  const month = paretoMonth.value
  const range = monthRange(month)
  if (!range) return
  const [start, end] = range
  const key = paretoCacheKey(start, end)
  if (!force) {
    const cached = getParetoCache(key)
    if (cached) {
      pareto.value = cached
      paretoError.value = ''
      paretoLoading.value = false
      return
    }
  }
  paretoLoading.value = true
  paretoError.value = ''
  try {
    const result = await fetchOrderPareto({ start_date: start, end_date: end })
    setParetoCache(key, result)
    // 请求期间可能已切换月份，仅当仍为当前月份时更新展示
    if (paretoMonth.value === month) {
      pareto.value = result
    }
  } catch (error) {
    paretoError.value = (error as Error).message
  } finally {
    paretoLoading.value = false
  }
}

function handleParetoRangeChange() {
  loadPareto(false)
}

// ----------------------------- 周度环比（实时汇总 + 结果表前十） -----------------------------
const weekSummary = ref<WeekRatioSummary | null>(null)
const weekGrowth = ref<WeekRatioTable | null>(null)
const weekDecline = ref<WeekRatioTable | null>(null)
const weekSummaryLoading = ref(false)
const weekTableLoading = ref(false)
const weekError = ref('')

/** 四张卡片文案：{周标签}-Week周环比 / {周标签}-Week销量，副标题保留中文说明 */
const weekCards = computed(() => {
  const cards = weekSummary.value?.cards ?? []
  return cards.map((card) => ({
    key: card.key,
    value: card.value,
    label: card.key === 'this_qty' ? `${card.week_label}-Week销量` : `${card.week_label}-Week周环比`,
    hint: card.key === 'this_qty' ? card.hint : `${card.title} · ${card.hint}`,
  }))
})

const weekTableMeta = computed(() => {
  const t = weekGrowth.value ?? weekDecline.value
  if (!t) return null
  return {
    cur: t.week_label,
    prev: t.prev_week_label,
    prev2: t.prev2_week_label,
    prev3: t.prev3_week_label,
    statDate: t.stat_date ?? '',
  }
})

/** 两张前十表共用同一套周标签表头，保证左右列宽一致 */
function weekQtyHeaders(meta: { prev3: string; prev2: string; prev: string; cur: string }) {
  return [
    { key: 'prev3_qty', label: `${meta.prev3}-Week销量` },
    { key: 'prev2_qty', label: `${meta.prev2}-Week销量` },
    { key: 'prev_qty', label: `${meta.prev}-Week销量` },
    { key: 'cur_qty', label: `${meta.cur}-Week销量` },
  ] as const
}

async function loadWeekSummary(force = false) {
  const key = weekRatioCacheKey('summary')
  if (!force) {
    const cached = getWeekRatioCache<WeekRatioSummary>(key)
    if (cached) {
      weekSummary.value = cached
      weekError.value = ''
      return
    }
  }
  weekSummaryLoading.value = true
  weekError.value = ''
  try {
    const result = await fetchWeekRatioSummary()
    setWeekRatioCache(key, result)
    weekSummary.value = result
  } catch (error) {
    weekError.value = (error as Error).message
  } finally {
    weekSummaryLoading.value = false
  }
}

async function loadWeekTables(force = false) {
  const targets: Array<{ dir: 'growth' | 'decline'; target: { value: WeekRatioTable | null } }> = [
    { dir: 'growth', target: weekGrowth },
    { dir: 'decline', target: weekDecline },
  ]
  const pending = targets.filter(({ dir, target }) => {
    if (force) return true
    const cached = getWeekRatioCache<WeekRatioTable>(weekRatioCacheKey(`table:${dir}`))
    if (cached) {
      target.value = cached
      return false
    }
    return true
  })
  if (!pending.length) {
    weekError.value = ''
    return
  }
  weekTableLoading.value = true
  try {
    await Promise.all(
      pending.map(async ({ dir, target }) => {
        const result = await fetchWeekRatioProducts(dir)
        setWeekRatioCache(weekRatioCacheKey(`table:${dir}`), result)
        target.value = result
      }),
    )
    weekError.value = ''
  } catch (error) {
    weekError.value = (error as Error).message
  } finally {
    weekTableLoading.value = false
  }
}

async function loadWeekRatio(force = false) {
  // 与产品帕累托一致：异步加载，不阻塞概览主体展示；命中客户端缓存直接展示
  void loadWeekSummary(force)
  void loadWeekTables(force)
}

/** 手动重算当周前十结果表（后端 DELETE + INSERT 后重新读取） */
async function handleWeekRefresh() {
  clearWeekRatioCache()
  await Promise.all([loadWeekSummary(true), loadWeekTables(true)])
}

// ----------------------------- 库存冗余（运营维度 / 区域维度核心库存 KPI） -----------------------------
type KpiKind = 'by-operation' | 'by-region'
interface KpiTableRow extends InventoryKpiRow {
  isTotal?: boolean
}

const operationOptions = ref<string[]>([])
const operationFilter = ref('')
const regionFilter = ref('')
const operationKpi = ref<InventoryKpi | null>(null)
const regionKpi = ref<InventoryKpi | null>(null)
const operationKpiLoading = ref(false)
const regionKpiLoading = ref(false)
const kpiError = ref('')

const operationKpiRows = computed<KpiTableRow[]>(() => withTotal(operationKpi.value))
const regionKpiRows = computed<KpiTableRow[]>(() => withTotal(regionKpi.value))

function withTotal(kpi: InventoryKpi | null): KpiTableRow[] {
  if (!kpi) return []
  const rows: KpiTableRow[] = [...(kpi.rows ?? [])]
  if (kpi.total) rows.push({ ...kpi.total, isTotal: true })
  return rows
}

function kpiRowClassName({ row }: { row: KpiTableRow }) {
  return row.isTotal ? 'kpi-total-row' : ''
}

function kpiInt(value: unknown) {
  const num = Number(value ?? 0)
  return Number.isFinite(num) ? Math.round(num).toLocaleString('en-US') : '0'
}

function kpiAmount(value: unknown) {
  const num = Number(value ?? 0)
  return Number.isFinite(num)
    ? num.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
    : '0.00'
}

function kpiRatio(value: unknown) {
  const num = Number(value ?? 0)
  return Number.isFinite(num) ? `${num.toFixed(2)}%` : '0.00%'
}

/** 异步加载库存 KPI：命中客户端缓存直接展示，否则请求后端（后端同样缓存）并写入缓存 */
async function loadInventoryKpi(kind: KpiKind, operation: string, force = false) {
  const key = inventoryKpiCacheKey(kind, operation)
  const target = kind === 'by-operation' ? operationKpi : regionKpi
  const loadingRef = kind === 'by-operation' ? operationKpiLoading : regionKpiLoading

  if (!force) {
    const cached = getInventoryKpiCache<InventoryKpi>(key)
    if (cached) {
      target.value = cached
      kpiError.value = ''
      return
    }
  }
  loadingRef.value = true
  try {
    const result = kind === 'by-operation'
      ? await fetchInventoryKpiByOperation(operation)
      : await fetchInventoryKpiByRegion(operation)
    setInventoryKpiCache(key, result)
    const current = kind === 'by-operation' ? operationFilter.value : regionFilter.value
    if (current === operation) {
      target.value = result
    }
    kpiError.value = ''
  } catch (error) {
    kpiError.value = (error as Error).message
  } finally {
    loadingRef.value = false
  }
}

function changeOperationFilter() {
  void loadInventoryKpi('by-operation', operationFilter.value || '')
}

function changeRegionFilter() {
  void loadInventoryKpi('by-region', regionFilter.value || '')
}

async function handleInventoryKpiRefresh() {
  clearInventoryKpiCache()
  await Promise.all([
    loadInventoryKpi('by-operation', operationFilter.value || '', true),
    loadInventoryKpi('by-region', regionFilter.value || '', true),
  ])
}

async function loadInventoryKpiAll(force = false) {
  // 与产品帕累托、周度环比一致：异步加载，不阻塞概览主体展示
  void loadInventoryKpi('by-operation', operationFilter.value || '', force)
  void loadInventoryKpi('by-region', regionFilter.value || '', force)
}

const summary = reactive<Record<string, number>>({})

const sections = reactive<Section[]>([
  {
    key: 'order',
    label: '订单',
    cards: [
      { key: 'yesterday_orders', label: '昨日订单量', hint: 'amz_order_asin_day 昨日包裹数合计', view: '/order-data', value: 0 },
      { key: 'yesterday_sales', label: '昨日销售额', hint: '昨日订单量 × 基本信息表对应链接价格（USD）', view: '/order-data', value: 0 },
      { key: 'this_week_sales', label: '本周销售额', hint: '本周（周一至今日）销售额（USD）', view: '/order-data', value: 0 },
      { key: 'last_week_sales', label: '上周销售额', hint: '上周（上周一至上周日）销售额（USD）', view: '/order-data', value: 0 },
      { key: 'last_month_sales', label: '上月销售额', hint: '上月（上月1日至月末）销售额（USD）', view: '/order-data', value: 0 },
      { key: 'this_month_sales', label: '本月销售额', hint: '本月（本月1日至今日）销售额（USD）', view: '/order-data', value: 0 },
    ],
  },
])

/** 销售额卡片对应的日期区间文案 */
function salesRange(key: string): string {
  const o = orderOverview.value
  if (!o) return ''
  if (key === 'this_week_sales') return o.this_week_range
  if (key === 'last_week_sales') return o.last_week_range
  if (key === 'last_month_sales') return o.last_month_range
  if (key === 'this_month_sales') return o.this_month_range
  return ''
}

async function loadOverview(forcePareto = false) {
  loading.value = true
  errorMessage.value = ''
  try {
    const order = await fetchOrderOverview()
    orderOverview.value = order
    Object.assign(summary, {
      yesterday_orders: order.yesterday_orders ?? 0,
      yesterday_sales: order.yesterday_sales ?? 0,
      this_week_sales: order.this_week_sales ?? 0,
      last_week_sales: order.last_week_sales ?? 0,
      last_month_sales: order.last_month_sales ?? 0,
      this_month_sales: order.this_month_sales ?? 0,
    })
    sections.forEach((section) =>
      section.cards.forEach((card) => {
        card.value = summary[card.key] ?? 0
      }),
    )
    loaded.value = true
    // 产品帕累托异步加载（不阻塞概览主体展示），命中缓存则直接展示
    void loadPareto(forcePareto)
    // 周度环比同样异步加载：四卡片实时查询，两张前十表读 amz_task_week_* 结果表
    void loadWeekRatio(forcePareto)
    // 库存冗余（运营/区域维度核心库存 KPI）异步加载，命中缓存直接展示
    void loadInventoryKpiAll(forcePareto)
  } catch (error) {
    errorMessage.value = (error as Error).message
    ElMessage.error(`数据概览加载失败：${(error as Error).message}`)
  } finally {
    loading.value = false
  }
}

async function openCard(card: Card) {
  if (loading.value) return
  if (card.metric) {
    await router.push({ path: card.view, query: { metric: card.metric } })
  } else {
    await router.push(card.view)
  }
}

/** 近 30 天订单柱状图 + 销售额折线图几何（双 Y 轴：左轴订单量，右轴销售额 USD）。 */
const orderChart = computed(() => {
  const points = orderOverview.value?.points ?? []
  if (!points.length) return null

  const width = 760
  const height = 240
  const padding = { top: 16, right: 56, bottom: 30, left: 44 }
  const plotWidth = width - padding.left - padding.right
  const plotHeight = height - padding.top - padding.bottom

  const max = Math.max(...points.map((p) => p.orders), 1)
  // 纵轴取整到「好看」的刻度，最多 4 条网格线
  const step = Math.max(Math.ceil(max / 4), 1)
  const top = step * 4
  const ticks = [0, step, step * 2, step * 3, top].filter((v) => v <= top)

  const salesValues = points.map((p) => Number(p.sales ?? 0))
  const salesMax = Math.max(...salesValues, 0)
  const salesStep = salesMax > 0 ? niceStep(salesMax / 4) : 1
  const salesTop = salesMax > 0 ? salesStep * 4 : 1
  const salesTicks = salesMax > 0
    ? [0, salesStep, salesStep * 2, salesStep * 3, salesTop].filter((v) => v <= salesTop)
    : [0]

  const slot = plotWidth / points.length
  const barWidth = Math.max(Math.min(slot * 0.62, 18), 3)
  const yAt = (value: number) => padding.top + plotHeight - (value / top) * plotHeight
  const ySalesAt = (value: number) => padding.top + plotHeight - (value / salesTop) * plotHeight

  const bars = points.map((point, index) => {
    const x = padding.left + slot * index + (slot - barWidth) / 2
    const y = yAt(point.orders)
    const sales = Number(point.sales ?? 0)
    return {
      date: point.date,
      orders: point.orders,
      sales,
      x,
      y,
      width: barWidth,
      height: Math.max(padding.top + plotHeight - y, point.orders > 0 ? 1.5 : 0),
      // 每 5 天标注一次日期，避免 30 个标签挤在一起
      showLabel: index % 5 === 0 || index === points.length - 1,
      label: point.date.slice(5),
    }
  })

  const linePoints = points.map((point, index) => ({
    date: point.date,
    sales: Number(point.sales ?? 0),
    x: padding.left + slot * index + slot / 2,
    y: ySalesAt(Number(point.sales ?? 0)),
  }))
  const salesPath = linePoints
    .map((pt, index) => `${index === 0 ? 'M' : 'L'}${pt.x.toFixed(1)},${pt.y.toFixed(1)}`)
    .join(' ')
  const totalSales = salesValues.reduce((sum, value) => sum + value, 0)

  return {
    width,
    height,
    padding,
    baseline: padding.top + plotHeight,
    ticks: ticks.map((value) => ({ value, y: yAt(value) })),
    salesTicks: salesTicks.map((value) => ({
      value,
      label: value >= 1000 ? `$${(value / 1000).toFixed(value % 1000 === 0 ? 0 : 1)}k` : `$${value}`,
      y: ySalesAt(value),
    })),
    bars,
    linePoints,
    salesPath,
    totalSales,
    hasSales: salesMax > 0,
    peak: Math.max(...points.map((p) => p.orders)),
  }
})

/** 产品帕累托：销售额柱状（左轴 USD）+ 累计占比折线（右轴 0~100%）。 */
const paretoChart = computed(() => {
  const data = pareto.value
  if (!data || !data.items.length) return null
  const items = data.items
  const n = items.length
  const slot = n > 60 ? 30 : 36
  const padLeft = 58
  const padRight = 58
  const width = Math.max(860, padLeft + padRight + n * slot)
  const height = 360
  const padding = { top: 24, right: padRight, bottom: 92, left: padLeft }
  const plotWidth = width - padding.left - padding.right
  const plotHeight = height - padding.top - padding.bottom
  const baseline = padding.top + plotHeight
  const maxSales = Math.max(...items.map((item) => Number(item.sales) || 0), 1)
  const step = niceStep(maxSales / 4)
  const top = step * 4
  const yLeft = (value: number) => padding.top + plotHeight - (value / top) * plotHeight
  const yRight = (percent: number) =>
    padding.top + plotHeight - (Math.min(Math.max(percent, 0), 100) / 100) * plotHeight

  const labelEvery = Math.max(1, Math.ceil(n / 12))
  const bars = items.map((item, index) => {
    const sales = Number(item.sales) || 0
    const cumulative = Number(item.cumulative) || 0
    const barWidth = Math.min(slot * 0.62, 22)
    const x = padding.left + slot * index + (slot - barWidth) / 2
    const y = yLeft(sales)
    const cx = padding.left + slot * index + slot / 2
    return {
      index,
      product: item.product,
      short: item.product.length > 10 ? `${item.product.slice(0, 9)}…` : item.product,
      sales,
      orders: item.orders,
      share: Number(item.share) || 0,
      cumulative,
      x,
      y,
      width: barWidth,
      height: Math.max(baseline - y, sales > 0 ? 1.5 : 0),
      cx,
      cy: yRight(cumulative),
      labelY: baseline + 12,
      showPercent: index === 0 || index === n - 1 || (index + 1) % labelEvery === 0,
    }
  })
  const linePath = bars
    .map((bar, index) => `${index === 0 ? 'M' : 'L'}${bar.cx.toFixed(1)},${bar.cy.toFixed(1)}`)
    .join(' ')

  const leftTicks = [0, 1, 2, 3, 4].map((k) => {
    const value = step * k
    return {
      value,
      y: yLeft(value),
      label: value >= 1000 ? `$${(value / 1000).toFixed(value % 1000 === 0 ? 0 : 1)}k` : `$${value}`,
    }
  })
  const rightTicks = [0, 20, 40, 60, 80, 100].map((value) => ({
    value,
    y: yRight(value),
    label: `${value}%`,
  }))

  return {
    width,
    height,
    padLeft,
    padRight,
    baseline,
    plotWidth,
    plotHeight,
    leftTicks,
    rightTicks,
    bars,
    linePath,
    ref80Y: yRight(80),
    maxSales,
  }
})

/** 把最大值切成 1/2/5×10^n 的「好看」刻度。 */
function niceStep(value: number) {
  if (!Number.isFinite(value) || value <= 0) return 1
  const exponent = Math.floor(Math.log10(value))
  const base = Math.pow(10, exponent)
  const fraction = value / base
  const nice = fraction <= 1 ? 1 : fraction <= 2 ? 2 : fraction <= 5 ? 5 : 10
  return nice * base
}

function money(value: unknown) {
  const num = Number(value ?? 0)
  if (!Number.isFinite(num)) return '$0.00'
  return `$${num.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

const yesterdayText = computed(() => {
  const value = orderOverview.value?.yesterday_orders
  return typeof value === 'number' ? value : 0
})

onMounted(() => {
  loadOverview()
  // 预热运营下拉选项：库存冗余两张表的运营筛选也用这份列表（后端按权限已过滤）
  fetchOperations()
    .then((res) => {
      operationOptions.value = res?.operations ?? []
    })
    .catch(() => undefined)
})
</script>

<template>
  <div class="overview-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`数据概览加载失败：${errorMessage}`" type="error" show-icon :closable="false" class="error" />

    <div class="overview-toolbar">
      <span class="caption">点击卡片可跳转到对应列表并带上筛选条件</span>
      <el-button type="primary" plain size="small" @click="loadOverview(true)">刷新数据概览</el-button>
    </div>

    <section v-for="section in sections" :key="section.key" class="section">
      <div class="section-heading">
        <h2>{{ section.label }}</h2>
        <span v-if="section.key === 'order' && orderOverview" class="section-meta">
          统计区间：{{ orderOverview.start_date }} 至 {{ orderOverview.end_date }}
        </span>
      </div>
      <div class="cards">
        <button
          v-for="card in section.key === 'order' ? section.cards.slice(0, 2) : section.cards"
          :key="card.key"
          type="button"
          class="overview-card"
          :class="`card-${section.key}`"
          :title="card.hint"
          @click="openCard(card)"
        >
          <span class="card-label">{{ card.label }}</span>
          <span class="card-value">{{ card.key.endsWith('_sales') ? money(card.value) : card.value }}</span>
          <span v-if="section.key === 'order' && card.key === 'yesterday_orders'" class="card-hint">
            昨日（{{ orderOverview?.yesterday ?? '—' }}）共 {{ yesterdayText }} 单
          </span>
          <span v-else-if="section.key === 'order' && card.key === 'yesterday_sales'" class="card-hint">
            昨日（{{ orderOverview?.yesterday ?? '—' }}）销售额（USD）
          </span>
          <span v-else class="card-hint">{{ card.hint }}</span>
        </button>
      </div>

      <div v-if="section.key === 'order'" class="cards sales-cards">
        <button
          v-for="card in section.cards.slice(2)"
          :key="card.key"
          type="button"
          class="overview-card card-order sales-card"
          :title="card.hint"
          @click="openCard(card)"
        >
          <span class="card-label">{{ card.label }}</span>
          <span class="card-value">{{ money(card.value) }}</span>
          <span class="card-hint">
            <template v-if="salesRange(card.key)">{{ salesRange(card.key) }} · </template>销售额（USD）
          </span>
        </button>
      </div>

      <div v-if="section.key === 'order' && orderChart" class="order-chart">
        <div class="chart-head">
          <span class="chart-title">
            近 30 天订单量与销售额
            <span class="legend"><i class="legend-bar"></i>订单量（左轴）</span>
            <span class="legend"><i class="legend-line"></i>销售额 USD（右轴）</span>
          </span>
          <span class="chart-meta">合计 {{ orderOverview?.total_orders ?? 0 }} 单 · 销售额 {{ money(orderChart.totalSales) }} · 单日最高 {{ orderChart.peak }} 单</span>
        </div>
        <svg :viewBox="`0 0 ${orderChart.width} ${orderChart.height}`" class="bar-chart" role="img" aria-label="近 30 天订单量与销售额图">
          <g v-for="tick in orderChart.ticks" :key="`t-${tick.value}`">
            <line
              :x1="orderChart.padding.left"
              :y1="tick.y"
              :x2="orderChart.width - orderChart.padding.right"
              :y2="tick.y"
              stroke="#eef2f3"
            />
            <text
              :x="orderChart.padding.left - 8"
              :y="tick.y + 4"
              text-anchor="end"
              fill="#909399"
              font-size="11"
            >{{ tick.value }}</text>
          </g>

          <g v-for="tick in orderChart.salesTicks" :key="`s-${tick.value}`">
            <text
              :x="orderChart.width - orderChart.padding.right + 8"
              :y="tick.y + 4"
              text-anchor="start"
              fill="#d98324"
              font-size="11"
            >{{ tick.label }}</text>
          </g>

          <g v-for="bar in orderChart.bars" :key="bar.date">
            <rect
              :x="bar.x"
              :y="bar.y"
              :width="bar.width"
              :height="bar.height"
              rx="2"
              fill="#2f9e6e"
              opacity="0.88"
            >
              <title>{{ bar.date }}：{{ bar.orders }} 单 · 销售额 {{ money(bar.sales) }}</title>
            </rect>
            <text
              v-if="bar.showLabel"
              :x="bar.x + bar.width / 2"
              :y="orderChart.baseline + 16"
              text-anchor="middle"
              fill="#909399"
              font-size="10"
            >{{ bar.label }}</text>
          </g>

          <path
            v-if="orderChart.hasSales"
            :d="orderChart.salesPath"
            fill="none"
            stroke="#d98324"
            stroke-width="2"
            stroke-linejoin="round"
            stroke-linecap="round"
          />
          <g v-if="orderChart.hasSales">
            <circle
              v-for="pt in orderChart.linePoints"
              :key="`pt-${pt.date}`"
              :cx="pt.x"
              :cy="pt.y"
              r="2.2"
              fill="#fff"
              stroke="#d98324"
              stroke-width="1.5"
            >
              <title>{{ pt.date }}：销售额 {{ money(pt.sales) }}</title>
            </circle>
          </g>

          <line
            :x1="orderChart.padding.left"
            :y1="orderChart.baseline"
            :x2="orderChart.width - orderChart.padding.right"
            :y2="orderChart.baseline"
            stroke="#dcdfe6"
          />
        </svg>
      </div>

      <p v-if="section.key === 'order' && orderOverview && orderOverview.latest_day !== orderOverview.yesterday" class="stale-hint">
        提示：库内最新订单日为 {{ orderOverview.latest_day ?? '无数据' }}，昨日（{{ orderOverview.yesterday }}）尚未导入订单。
      </p>
    </section>

    <section class="section pareto-section">
      <div class="section-heading pareto-head">
        <h2>产品帕累托</h2>
      </div>
      <div class="pareto-toolbar">
        <el-select
          v-model="paretoMonth"
          size="small"
          class="pareto-month"
          placeholder="选择月份"
          @change="handleParetoRangeChange"
        >
          <el-option
            v-for="item in paretoMonthOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <span v-if="pareto" class="section-meta">
          {{ pareto.start }} ~ {{ pareto.end }} · 合计销售额 {{ money(pareto.total_sales) }} · {{ pareto.total_orders }} 单 · {{ pareto.product_count }} 个产品
        </span>
        <span class="pareto-legend">
          <span class="legend"><i class="legend-bar"></i>销售额（USD，左轴）</span>
          <span class="legend"><i class="legend-line"></i>累计占比%（右轴）</span>
        </span>
      </div>

      <el-alert
        v-if="paretoError"
        :title="`产品帕累托加载失败：${paretoError}`"
        type="error"
        show-icon
        :closable="false"
      />

      <div v-loading="paretoLoading" class="pareto-body">
        <div v-if="paretoChart" class="pareto-scroll">
          <svg
            :width="paretoChart.width"
            :height="paretoChart.height"
            :viewBox="`0 0 ${paretoChart.width} ${paretoChart.height}`"
            role="img"
            aria-label="产品帕累托图（销售额柱状 + 累计占比折线）"
          >
            <g v-for="tick in paretoChart.leftTicks" :key="`pl-${tick.value}`">
              <line
                :x1="paretoChart.padLeft"
                :y1="tick.y"
                :x2="paretoChart.width - paretoChart.padRight"
                :y2="tick.y"
                stroke="#eef2f3"
              />
              <text
                :x="paretoChart.padLeft - 8"
                :y="tick.y + 4"
                text-anchor="end"
                fill="#909399"
                font-size="11"
              >{{ tick.label }}</text>
            </g>

            <line
              :x1="paretoChart.padLeft"
              :y1="paretoChart.ref80Y"
              :x2="paretoChart.width - paretoChart.padRight"
              :y2="paretoChart.ref80Y"
              stroke="#f0c78a"
              stroke-width="1"
              stroke-dasharray="4 3"
            />

            <g v-for="tick in paretoChart.rightTicks" :key="`pr-${tick.value}`">
              <text
                :x="paretoChart.width - paretoChart.padRight + 8"
                :y="tick.y + 4"
                text-anchor="start"
                fill="#d98324"
                font-size="11"
              >{{ tick.label }}</text>
            </g>

            <g v-for="bar in paretoChart.bars" :key="`bar-${bar.index}`">
              <rect
                :x="bar.x"
                :y="bar.y"
                :width="bar.width"
                :height="bar.height"
                rx="2"
                fill="#409eff"
                opacity="0.85"
              >
                <title>{{ bar.product }}：销售额 {{ money(bar.sales) }} · {{ bar.orders }} 单 · 占比 {{ bar.share }}% · 累计 {{ bar.cumulative }}%</title>
              </rect>
              <text
                :x="bar.cx"
                :y="bar.labelY"
                text-anchor="end"
                fill="#909399"
                font-size="10"
                :transform="`rotate(-42 ${bar.cx} ${bar.labelY})`"
              >{{ bar.short }}</text>
            </g>

            <path
              :d="paretoChart.linePath"
              fill="none"
              stroke="#d98324"
              stroke-width="1.8"
              stroke-linejoin="round"
              stroke-linecap="round"
            />

            <g v-for="bar in paretoChart.bars" :key="`pt-${bar.index}`">
              <circle
                :cx="bar.cx"
                :cy="bar.cy"
                r="2.4"
                fill="#fff"
                stroke="#d98324"
                stroke-width="1.4"
              >
                <title>{{ bar.product }}：累计占比 {{ bar.cumulative }}%</title>
              </circle>
              <text
                v-if="bar.showPercent"
                :x="bar.cx"
                :y="bar.cy - 8"
                text-anchor="middle"
                fill="#d98324"
                font-size="10"
              >{{ bar.cumulative.toFixed(1) }}%</text>
            </g>
          </svg>
        </div>
        <div v-else-if="!paretoLoading && !paretoError" class="pareto-empty">
          所选日期范围内暂无销售额数据，请调整日期筛选或先在「订单列表」导入订单
        </div>
      </div>
    </section>

    <section class="section week-ratio-section">
      <div class="section-heading week-ratio-head">
        <h2>周度环比</h2>
        <span v-if="weekTableMeta" class="section-meta">
          统计周 {{ weekTableMeta.cur }} 对比 {{ weekTableMeta.prev }}
          <template v-if="weekTableMeta.statDate"> · 统计日 {{ weekTableMeta.statDate }}</template>
        </span>
        <el-button class="week-ratio-refresh" size="small" type="primary" plain :loading="weekSummaryLoading || weekTableLoading" @click="handleWeekRefresh">
          重新计算
        </el-button>
      </div>

      <el-alert v-if="weekError" :title="`周度环比加载失败：${weekError}`" type="error" show-icon :closable="false" />

      <div class="week-cards" v-loading="weekSummaryLoading">
        <div v-for="card in weekCards" :key="card.key" class="week-card" :title="card.hint">
          <span class="week-card-label">{{ card.label }}</span>
          <span class="week-card-value" :class="card.key === 'this_qty' ? '' : card.value > 0 ? 'up' : card.value < 0 ? 'down' : ''">
            {{ card.value > 0 && card.key !== 'this_qty' ? '+' : '' }}{{ card.value.toLocaleString('en-US') }}
          </span>
          <span class="week-card-hint">{{ card.hint }}</span>
        </div>
      </div>

      <div class="week-tables" v-loading="weekTableLoading">
        <div class="week-table-block">
          <div class="week-table-title">
            <span class="dot up"></span>周环比增长前十
          </div>
          <el-table :data="weekGrowth?.items ?? []" size="small" border height="360" empty-text="本周暂无增长产品">
            <el-table-column prop="product_name" label="中文名" min-width="120" show-overflow-tooltip />
            <el-table-column label="运营" width="76" show-overflow-tooltip>
              <template #default="{ row }">{{ row.operation || '—' }}</template>
            </el-table-column>
            <el-table-column label="链接" width="84" show-overflow-tooltip>
              <template #default="{ row }">
                <el-link v-if="row.link" :href="row.link" target="_blank" rel="noopener" type="primary" :underline="false">打开链接</el-link>
                <span v-else>—</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="col in weekQtyHeaders(weekTableMeta ?? { prev3: '', prev2: '', prev: '', cur: '' })"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              width="96"
              align="right"
            />
            <el-table-column :label="`${weekTableMeta?.cur ?? ''}-Week周环比`" width="116" align="right">
              <template #default="{ row }">
                <span :class="row.diff_qty > 0 ? 'diff up' : row.diff_qty < 0 ? 'diff down' : 'diff'">
                  {{ row.diff_qty > 0 ? '+' : '' }}{{ row.diff_qty }}
                </span>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="week-table-block">
          <div class="week-table-title">
            <span class="dot down"></span>周环比下降前十
          </div>
          <el-table :data="weekDecline?.items ?? []" size="small" border height="360" empty-text="本周暂无下降产品">
            <el-table-column prop="product_name" label="中文名" min-width="120" show-overflow-tooltip />
            <el-table-column label="运营" width="76" show-overflow-tooltip>
              <template #default="{ row }">{{ row.operation || '—' }}</template>
            </el-table-column>
            <el-table-column label="链接" width="84" show-overflow-tooltip>
              <template #default="{ row }">
                <el-link v-if="row.link" :href="row.link" target="_blank" rel="noopener" type="primary" :underline="false">打开链接</el-link>
                <span v-else>—</span>
              </template>
            </el-table-column>
            <el-table-column
              v-for="col in weekQtyHeaders(weekTableMeta ?? { prev3: '', prev2: '', prev: '', cur: '' })"
              :key="col.key"
              :prop="col.key"
              :label="col.label"
              width="96"
              align="right"
            />
            <el-table-column :label="`${weekTableMeta?.cur ?? ''}-Week周环比`" width="116" align="right">
              <template #default="{ row }">
                <span :class="row.diff_qty > 0 ? 'diff up' : row.diff_qty < 0 ? 'diff down' : 'diff'">
                  {{ row.diff_qty > 0 ? '+' : '' }}{{ row.diff_qty }}
                </span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </div>
      <p class="week-ratio-note">
        增长/下降前十由每日 00:10 定时任务写入 <code>amz_task_week_growth</code> / <code>amz_task_week_decline</code> 结果表，页面直接读取结果表；四张卡片为实时计算。
      </p>
    </section>

    <section class="section inventory-kpi-section">
      <div class="section-heading kpi-head">
        <h2>库存冗余</h2>
        <span class="section-meta">
          最近一次库存快照<template v-if="operationKpi?.import_date">（{{ operationKpi.import_date }}）</template>
          · 库龄90以上数量 / 冗余库存数量 × 采购成本，占比 ÷ 在库库存金额
        </span>
        <el-button
          class="section-refresh"
          size="small"
          type="primary"
          plain
          :loading="operationKpiLoading || regionKpiLoading"
          @click="handleInventoryKpiRefresh"
        >
          重新计算
        </el-button>
      </div>

      <el-alert
        v-if="kpiError"
        :title="`库存冗余加载失败：${kpiError}`"
        type="error"
        show-icon
        :closable="false"
      />

      <div class="kpi-block">
        <div class="kpi-block-head">
          <span class="kpi-block-title">运营维度核心库存KPI</span>
          <el-select
            v-model="operationFilter"
            size="small"
            class="kpi-select"
            placeholder="运营人员"
            clearable
            @change="changeOperationFilter"
          >
            <el-option v-for="name in operationOptions" :key="name" :label="name" :value="name" />
          </el-select>
          <span class="section-meta">
            {{ operationKpi?.rows?.length ? `共 ${operationKpi.rows.length} 个运营` : '暂无库存数据' }}
          </span>
        </div>
        <el-table
          v-loading="operationKpiLoading"
          :data="operationKpiRows"
          size="small"
          border
          class="kpi-table"
          :row-class-name="kpiRowClassName"
          empty-text="暂无库存数据，请先在「库存列表」导入库存文件"
        >
          <el-table-column prop="name" label="运营人员" min-width="110" fixed="left" />
          <el-table-column prop="qty90" label="库龄90以上数量" min-width="120" align="right">
            <template #default="{ row }">{{ kpiInt(row.qty90) }}</template>
          </el-table-column>
          <el-table-column prop="amount90" label="库龄90+库存金额" min-width="130" align="right">
            <template #default="{ row }">{{ kpiAmount(row.amount90) }}</template>
          </el-table-column>
          <el-table-column prop="ratio90" label="库龄90+金额占比" min-width="130" align="right">
            <template #default="{ row }">{{ kpiRatio(row.ratio90) }}</template>
          </el-table-column>
          <el-table-column prop="redundant_qty" label="冗余库存数量" min-width="116" align="right">
            <template #default="{ row }">{{ kpiInt(row.redundant_qty) }}</template>
          </el-table-column>
          <el-table-column prop="redundant_amount" label="冗余库存金额" min-width="126" align="right">
            <template #default="{ row }">{{ kpiAmount(row.redundant_amount) }}</template>
          </el-table-column>
          <el-table-column prop="redundant_ratio" label="冗余金额占比" min-width="116" align="right">
            <template #default="{ row }">{{ kpiRatio(row.redundant_ratio) }}</template>
          </el-table-column>
          <el-table-column prop="in_stock_amount" label="在库库存金额" min-width="130" align="right">
            <template #default="{ row }">{{ kpiAmount(row.in_stock_amount) }}</template>
          </el-table-column>
        </el-table>
      </div>

      <div class="kpi-block">
        <div class="kpi-block-head">
          <span class="kpi-block-title">区域维度核心库存KPI</span>
          <el-select
            v-model="regionFilter"
            size="small"
            class="kpi-select"
            placeholder="运营人员"
            clearable
            @change="changeRegionFilter"
          >
            <el-option v-for="name in operationOptions" :key="name" :label="name" :value="name" />
          </el-select>
          <span class="section-meta">
            {{ regionKpi?.rows?.length ? `共 ${regionKpi.rows.length} 个区域` : '暂无库存数据' }}
          </span>
        </div>
        <el-table
          v-loading="regionKpiLoading"
          :data="regionKpiRows"
          size="small"
          border
          class="kpi-table"
          :row-class-name="kpiRowClassName"
          empty-text="暂无库存数据，请先在「库存列表」导入库存文件"
        >
          <el-table-column prop="name" label="区域" min-width="104" fixed="left" />
          <el-table-column prop="qty90" label="库龄90以上数量" min-width="120" align="right">
            <template #default="{ row }">{{ kpiInt(row.qty90) }}</template>
          </el-table-column>
          <el-table-column prop="amount90" label="库龄90+库存金额" min-width="130" align="right">
            <template #default="{ row }">{{ kpiAmount(row.amount90) }}</template>
          </el-table-column>
          <el-table-column prop="ratio90" label="库龄90+金额占比" min-width="130" align="right">
            <template #default="{ row }">{{ kpiRatio(row.ratio90) }}</template>
          </el-table-column>
          <el-table-column prop="redundant_qty" label="冗余库存数量" min-width="116" align="right">
            <template #default="{ row }">{{ kpiInt(row.redundant_qty) }}</template>
          </el-table-column>
          <el-table-column prop="redundant_amount" label="冗余库存金额" min-width="126" align="right">
            <template #default="{ row }">{{ kpiAmount(row.redundant_amount) }}</template>
          </el-table-column>
          <el-table-column prop="redundant_ratio" label="冗余金额占比" min-width="116" align="right">
            <template #default="{ row }">{{ kpiRatio(row.redundant_ratio) }}</template>
          </el-table-column>
          <el-table-column prop="in_stock_amount" label="在库库存金额" min-width="130" align="right">
            <template #default="{ row }">{{ kpiAmount(row.in_stock_amount) }}</template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <div v-if="loaded && !loading" class="footnote">数据来自订单表汇总字段。</div>
  </div>
</template>

<style scoped>
.overview-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.error {
  margin-bottom: 4px;
}

.overview-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  color: #909399;
  font-size: 12px;
}

.caption {
  color: #909399;
}

.section {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px;
}

.section-heading {
  display: flex;
  align-items: baseline;
  gap: 12px;
  margin-bottom: 12px;
}

.section-heading h2 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.section-meta {
  font-size: 12px;
  color: #909399;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 12px;
}

/* 本周/上周/上月/本月销售额：与上方卡片同尺寸，间距放宽、单独成行 */
.sales-cards {
  margin-top: 16px;
  padding-top: 16px;
  border-top: 1px dashed #ebeef5;
  grid-template-columns: repeat(auto-fill, minmax(190px, 1fr));
  gap: 20px;
}

.sales-card {
  background: #f7fbf9;
}

.overview-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px;
  border: 1px solid #ebeef5;
  border-left-width: 4px;
  border-radius: 8px;
  background: #fafcff;
  cursor: pointer;
  text-align: left;
  transition: box-shadow 0.15s ease, transform 0.15s ease;
}

.overview-card:hover {
  box-shadow: 0 4px 14px rgba(31, 39, 51, 0.12);
  transform: translateY(-1px);
}

.card-order {
  border-left-color: #2f9e6e;
}

.card-basic {
  border-left-color: #2f6fed;
}

.card-todo {
  border-left-color: #d48806;
}

.card-stock {
  border-left-color: #12a150;
}

.card-label {
  font-size: 13px;
  color: #606266;
}

.card-value {
  font-size: 28px;
  font-weight: 600;
  line-height: 1.1;
  color: #1f2733;
}

.card-hint {
  font-size: 12px;
  color: #a8abb2;
}

.footnote {
  font-size: 12px;
  color: #a8abb2;
}

.order-chart {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed #ebeef5;
}

.chart-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 6px;
}

.chart-title {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 13px;
  color: #606266;
}

.legend {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11px;
  color: #909399;
  font-weight: 400;
}

.legend-bar {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 2px;
  background: rgba(47, 158, 110, 0.88);
}

.legend-line {
  display: inline-block;
  width: 14px;
  height: 0;
  border-top: 2px solid #d98324;
}

.chart-meta {
  font-size: 12px;
  color: #909399;
}

.bar-chart {
  display: block;
  width: 100%;
  height: auto;
}

.pareto-head {
  margin-bottom: 4px;
}

.pareto-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.pareto-month {
  width: 118px;
}

.pareto-legend {
  display: inline-flex;
  align-items: center;
  gap: 14px;
  margin-left: auto;
}

.pareto-body {
  min-height: 200px;
}

.pareto-scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}

.pareto-empty {
  text-align: center;
  font-size: 13px;
  color: #909399;
  padding: 40px 0;
}

.stale-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #b26a00;
}

/* ----------------------------- 周度环比 ----------------------------- */
.week-ratio-head {
  margin-bottom: 10px;
}

.week-ratio-refresh {
  margin-left: auto;
}

.week-cards {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 14px;
}

.week-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 14px;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fafcff;
}

.week-card-label {
  font-size: 13px;
  color: #606266;
}

.week-card-value {
  font-size: 26px;
  font-weight: 600;
  line-height: 1.15;
  color: #1f2733;
}

/* 中文习惯：涨红跌绿 */
.week-card-value.up,
.diff.up {
  color: #f56c6c;
}

.week-card-value.down,
.diff.down {
  color: #2f9e6e;
}

.week-card-hint {
  font-size: 12px;
  color: #a8abb2;
}

.week-tables {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.week-table-block {
  min-width: 0;
}

.week-table-title {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #c0c4cc;
}

.dot.up {
  background: #f56c6c;
}

.dot.down {
  background: #2f9e6e;
}

.week-ratio-note {
  margin: 10px 0 0;
  font-size: 12px;
  color: #a8abb2;
}

.week-ratio-note code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  color: #909399;
}

@media (max-width: 1200px) {
  .week-cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .week-tables {
    grid-template-columns: minmax(0, 1fr);
  }
}

/* ----------------------------- 库存冗余（核心库存 KPI） ----------------------------- */
.kpi-head {
  margin-bottom: 10px;
}

.section-refresh {
  margin-left: auto;
}

.kpi-block + .kpi-block {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px dashed #ebeef5;
}

.kpi-block-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.kpi-block-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.kpi-select {
  width: 140px;
}

.kpi-table :deep(.kpi-total-row) {
  font-weight: 600;
}

.kpi-table :deep(.kpi-total-row td.el-table__cell) {
  background: #f7f9fc;
}
</style>