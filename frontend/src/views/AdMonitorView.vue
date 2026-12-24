<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  fetchAdGroupDetail,
  fetchAdMonitorDashboard,
  fetchAdMonitorMeta,
  importAdPushFolder,
} from '@/api/adPush'
import { useAuthStore } from '@/stores/auth'
import type {
  AdGroupRow,
  AdMonitorProductRow,
  AdMonitorSummary,
  AdMonitorTrendPoint,
  AdGroupPage,
  AdMonitorMeta,
} from '@/types/business'

type Mode = 'week' | 'month'
type MetricKey = 'sales7d' | 'spend' | 'impressions' | 'clicks' | 'ctr' | 'acos'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const mode = ref<Mode>('week')
const dateRange = ref<[string, string] | null>(null)
const currency = ref('')
const portfolio = ref('')
const search = ref('')

const metaData = reactive<AdMonitorMeta>({
  min_period: '',
  max_period: '',
  currencies: [],
  portfolios: [],
  default_currency: '',
})

const summary = ref<AdMonitorSummary>({
  productCount: 0,
  impressions: 0,
  clicks: 0,
  spend: 0,
  sales7d: 0,
  units7d: 0,
})
const trend = ref<AdMonitorTrendPoint[]>([])
const rows = ref<AdMonitorProductRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const importing = ref(false)
const errorMessage = ref('')

const folderInput = ref<HTMLInputElement | null>(null)

// ----------------------------- 趋势图 -----------------------------
const trendMetric = ref<MetricKey>('sales7d')
const metricOptions: { value: MetricKey; label: string }[] = [
  { value: 'sales7d', label: '7天总销售额' },
  { value: 'spend', label: '花费' },
  { value: 'impressions', label: '展示量' },
  { value: 'clicks', label: '点击量' },
  { value: 'ctr', label: 'CTR' },
  { value: 'acos', label: 'ACOS' },
]
const activeMetricLabel = computed(
  () => metricOptions.find((item) => item.value === trendMetric.value)?.label ?? '',
)

const chartWrap = ref<HTMLElement | null>(null)
const chartWidth = ref(960)
const chartHeight = 260
const hoverIndex = ref<number | null>(null)
let resizeObserver: ResizeObserver | null = null

const intFormatter = new Intl.NumberFormat('en-US')
const moneyFormatter = new Intl.NumberFormat('en-US', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

function toNumber(value: unknown): number {
  const num = Number(value)
  return Number.isFinite(num) ? num : 0
}

function formatInt(value: unknown): string {
  return intFormatter.format(Math.round(toNumber(value)))
}

function formatMoney(value: unknown): string {
  return moneyFormatter.format(toNumber(value))
}

/** 由汇总后的分子 / 分母重新计算比率（避免直接平均比率） */
function ratioPercent(numerator: unknown, denominator: unknown): string {
  const den = toNumber(denominator)
  if (!den) return '—'
  return `${((toNumber(numerator) / den) * 100).toFixed(2)}%`
}

function ratioMoney(numerator: unknown, denominator: unknown): string {
  const den = toNumber(denominator)
  if (!den) return '—'
  return formatMoney(toNumber(numerator) / den)
}

// ----------------------------- 汇总卡片 -----------------------------
const summaryCards = computed(() => {
  const s = summary.value
  return [
    { label: '展示量', value: formatInt(s.impressions) },
    { label: '点击量', value: formatInt(s.clicks) },
    { label: 'CTR', value: ratioPercent(s.clicks, s.impressions) },
    { label: 'CPC', value: ratioMoney(s.spend, s.clicks) },
    { label: '花费', value: formatMoney(s.spend) },
    { label: '7天总销售额', value: formatMoney(s.sales7d) },
    { label: '7天总订单', value: formatInt(s.units7d) },
    { label: '7天转化率', value: ratioPercent(s.units7d, s.clicks) },
    { label: 'ACOS', value: ratioPercent(s.spend, s.sales7d) },
    { label: 'TACOS', value: '—' },
  ]
})

// ----------------------------- 趋势计算 -----------------------------
function metricValue(point: AdMonitorTrendPoint, metric: MetricKey): number {
  switch (metric) {
    case 'ctr':
      return toNumber(point.impressions) ? toNumber(point.clicks) / toNumber(point.impressions) : 0
    case 'acos':
      return toNumber(point.sales7d) ? toNumber(point.spend) / toNumber(point.sales7d) : 0
    case 'spend':
      return toNumber(point.spend)
    case 'impressions':
      return toNumber(point.impressions)
    case 'clicks':
      return toNumber(point.clicks)
    default:
      return toNumber(point.sales7d)
  }
}

function isPercentMetric(metric: MetricKey): boolean {
  return metric === 'ctr' || metric === 'acos'
}

function niceStep(raw: number): number {
  if (raw <= 0) return 1
  const exponent = Math.floor(Math.log10(raw))
  const fraction = raw / 10 ** exponent
  const candidates = [1, 1.5, 2, 2.5, 3, 4, 5, 6, 8, 10]
  const niceFraction = candidates.find((item) => fraction <= item) ?? 10
  return niceFraction * 10 ** exponent
}

function formatAxisValue(value: number, metric: MetricKey): string {
  if (isPercentMetric(metric)) {
    const percent = value * 100
    return `${percent >= 1 ? percent.toFixed(0) : percent.toFixed(2)}%`
  }
  if (value >= 1000) return `${(value / 1000).toFixed(value >= 10000 ? 0 : 1)}k`
  if (metric === 'spend' || metric === 'sales7d') {
    return value >= 100 ? value.toFixed(0) : moneyFormatter.format(value)
  }
  return intFormatter.format(Math.round(value))
}

function formatMetricValue(value: number): string {
  if (isPercentMetric(trendMetric.value)) return `${(value * 100).toFixed(2)}%`
  if (trendMetric.value === 'spend' || trendMetric.value === 'sales7d') return formatMoney(value)
  return formatInt(value)
}

function parseDay(value: string): Date {
  const [year, month, day] = value.split('-').map(Number)
  return new Date(Date.UTC(year || 1970, (month || 1) - 1, day || 1))
}

function formatDay(date: Date): string {
  const year = date.getUTCFullYear()
  const month = String(date.getUTCMonth() + 1).padStart(2, '0')
  const day = String(date.getUTCDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/** 生成所选时间范围内的完整周期桶：周维度按周期起始日每 7 天一个桶，月维度按月 */
function periodBuckets(range: [string, string], currentMode: Mode, anchorWeekday: number): string[] {
  const start = parseDay(range[0])
  const end = parseDay(range[1])
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime()) || start > end) return []
  const buckets: string[] = []
  if (currentMode === 'month') {
    let year = start.getUTCFullYear()
    let month = start.getUTCMonth()
    const endKey = end.getUTCFullYear() * 12 + end.getUTCMonth()
    while (year * 12 + month <= endKey && buckets.length < 240) {
      buckets.push(`${year}-${String(month + 1).padStart(2, '0')}`)
      month += 1
      if (month > 11) {
        month = 0
        year += 1
      }
    }
    return buckets
  }
  const offset = (start.getUTCDay() - anchorWeekday + 7) % 7
  const aligned = new Date(start.getTime() - offset * 86400000)
  for (let time = aligned.getTime(); time <= end.getTime() && buckets.length < 240; time += 7 * 86400000) {
    buckets.push(formatDay(new Date(time)))
  }
  return buckets
}

function emptyTrendPoint(period: string): AdMonitorTrendPoint {
  return { period, impressions: 0, clicks: 0, spend: 0, sales7d: 0, units7d: 0 }
}

/** 趋势数据按所选时间范围补齐每个周期（无数据的周期补 0），保证横轴与时间对应 */
const trendSeries = computed<AdMonitorTrendPoint[]>(() => {
  const data = trend.value
  if (!data.length) return []
  const range = dateRange.value
  if (!range || !range[0] || !range[1]) return data
  const anchorWeekday = mode.value === 'week' ? parseDay(data[0].period).getUTCDay() : 0
  const buckets = periodBuckets(range, mode.value, anchorWeekday)
  if (!buckets.length) return data
  const keySet = new Set(buckets)
  // 数据点不在桶网格内（极端情况）时直接返回原始数据，避免丢点
  if (!data.every((item) => keySet.has(item.period))) return data
  const map = new Map(data.map((item) => [item.period, item]))
  return buckets.map((period) => map.get(period) ?? emptyTrendPoint(period))
})

/** 悬停提示里的周期文案：周维度显示周期区间，月维度显示月份 */
function periodLabel(period: string): string {
  if (mode.value === 'month') return period
  const start = parseDay(period)
  return `${period} ~ ${formatDay(new Date(start.getTime() + 6 * 86400000)).slice(5)}`
}

const chartData = computed(() => {
  const width = Math.max(chartWidth.value, 320)
  const padLeft = 62
  const padRight = 26
  const padTop = 18
  const padBottom = 34
  const plotWidth = Math.max(width - padLeft - padRight, 10)
  const plotHeight = chartHeight - padTop - padBottom
  const plotBottom = padTop + plotHeight

  const rawPoints = trendSeries.value.map((item) => ({
    period: item.period,
    value: metricValue(item, trendMetric.value),
  }))
  const maxRaw = rawPoints.reduce((max, item) => Math.max(max, item.value), 0)
  let yMax = 1
  if (maxRaw > 0) {
    yMax = niceStep(maxRaw / 4) * 4
  }
  const yTicks = [0, 1, 2, 3, 4].map((index) => {
    const value = (yMax * (4 - index)) / 4
    const y = padTop + (index / 4) * plotHeight
    return { y, label: formatAxisValue(value, trendMetric.value) }
  })
  const points = rawPoints.map((item, index) => ({
    ...item,
    x:
      rawPoints.length === 1
        ? padLeft + plotWidth / 2
        : padLeft + (index / (rawPoints.length - 1)) * plotWidth,
    y: padTop + plotHeight - (yMax === 0 ? 0 : (item.value / yMax) * plotHeight),
  }))
  const linePath = points
    .map((point, index) => `${index === 0 ? 'M' : 'L'} ${point.x.toFixed(1)} ${point.y.toFixed(1)}`)
    .join(' ')
  const areaPath = points.length
    ? `${linePath} L ${points[points.length - 1].x.toFixed(1)} ${plotBottom} L ${points[0].x.toFixed(1)} ${plotBottom} Z`
    : ''

  const bandHalf =
    points.length > 1 ? Math.max(plotWidth / (points.length - 1) / 2, 14) : plotWidth / 2

  return {
    padLeft,
    padRight,
    padTop,
    plotBottom,
    plotHeight,
    points,
    yTicks,
    linePath,
    areaPath,
    bandHalf,
  }
})

const hoverPoint = computed(() => {
  if (hoverIndex.value === null) return null
  return chartData.value.points[hoverIndex.value] ?? null
})

const tooltip = computed(() => {
  const point = hoverPoint.value
  if (!point) return { x: 0, y: 0 }
  let x = point.x + 12
  if (x + 200 > chartWidth.value - 6) x = point.x - 200 - 12
  let y = point.y - 66
  if (y < 4) y = point.y + 14
  return { x, y }
})

function showXLabel(index: number): boolean {
  const length = chartData.value.points.length
  if (length <= 10) return true
  const step = Math.ceil(length / 10)
  return index % step === 0 || index === length - 1
}

function xLabel(period: string): string {
  if (mode.value === 'month') return period
  return trendSeries.value.length <= 6 ? period : period.slice(5)
}

// ----------------------------- 数据加载 -----------------------------
function filterParams() {
  return {
    mode: mode.value,
    start: dateRange.value?.[0] ?? '',
    end: dateRange.value?.[1] ?? '',
    currency: currency.value,
    portfolio: portfolio.value,
    search: search.value.trim(),
  }
}

async function reloadPortfolios() {
  const meta = await fetchAdMonitorMeta(currency.value)
  metaData.portfolios = meta.portfolios ?? []
  if (portfolio.value && !metaData.portfolios.includes(portfolio.value)) {
    portfolio.value = ''
  }
}

/** 默认时间范围：截止最新数据周期的最近 3 个月（数据不足 3 个月时从最早周期开始） */
function buildDefaultRange(): [string, string] | null {
  const min = metaData.min_period
  const max = metaData.max_period
  if (!min || !max) return null
  const end = parseDay(max)
  const target = formatDay(
    new Date(Date.UTC(end.getUTCFullYear(), end.getUTCMonth() - 3, end.getUTCDate())),
  )
  return [target > min ? target : min, max]
}

async function loadMeta(resetFilters: boolean) {
  const meta = await fetchAdMonitorMeta()
  metaData.min_period = meta.min_period ?? ''
  metaData.max_period = meta.max_period ?? ''
  metaData.currencies = meta.currencies ?? []
  metaData.portfolios = meta.portfolios ?? []
  metaData.default_currency = meta.default_currency ?? ''
  if (resetFilters || !dateRange.value) {
    dateRange.value = buildDefaultRange()
  }
  if (!currency.value || (metaData.currencies.length && !metaData.currencies.includes(currency.value))) {
    currency.value = metaData.default_currency || metaData.currencies[0] || ''
  }
  // 广告组合选项随当前币种联动：只列出该币种下有数据的组合
  await reloadPortfolios()
}

async function loadDashboard() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchAdMonitorDashboard({
      ...filterParams(),
      page: page.value,
      page_size: pageSize.value,
    })
    summary.value = result.summary ?? summary.value
    trend.value = result.trend ?? []
    rows.value = result.rows ?? []
    total.value = result.total ?? 0
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function initPage() {
  loading.value = true
  try {
    await loadMeta(true)
  } catch (error) {
    errorMessage.value = (error as Error).message
    loading.value = false
    return
  }
  await loadDashboard()
}

function handleQuery() {
  page.value = 1
  loadDashboard()
}

function handleFilterChange() {
  page.value = 1
  loadDashboard()
}

async function handleCurrencyChange() {
  try {
    await reloadPortfolios()
  } catch (error) {
    errorMessage.value = (error as Error).message
  }
  handleFilterChange()
}

function setMode(value: Mode) {
  if (mode.value === value) return
  mode.value = value
  handleQuery()
}

const hasFilter = computed(() => {
  const start = dateRange.value?.[0] ?? ''
  const end = dateRange.value?.[1] ?? ''
  const defaultRange = buildDefaultRange()
  return (
    start !== (defaultRange?.[0] ?? '') ||
    end !== (defaultRange?.[1] ?? '') ||
    currency.value !== metaData.default_currency ||
    portfolio.value !== '' ||
    search.value.trim() !== ''
  )
})

function handleReset() {
  dateRange.value = buildDefaultRange()
  currency.value = metaData.default_currency || metaData.currencies[0] || ''
  portfolio.value = ''
  search.value = ''
  handleQuery()
}

let searchTimer: ReturnType<typeof setTimeout> | undefined
watch(search, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    handleQuery()
  }, 350)
})
onBeforeUnmount(() => {
  if (searchTimer) clearTimeout(searchTimer)
})

// ----------------------------- 导入文件夹 -----------------------------
function triggerImport() {
  folderInput.value?.click()
}

async function onFolderChange(event: Event) {
  const target = event.target as HTMLInputElement
  const allFiles = Array.from(target.files ?? [])
  target.value = ''
  const files = allFiles.filter(
    (file) => /\.(xlsx|xls)$/i.test(file.name) && !file.name.startsWith('~$'),
  )
  if (!files.length) {
    ElMessage.warning('所选文件夹内没有可导入的表格文件（.xlsx / .xls）')
    return
  }
  importing.value = true
  try {
    const result = await importAdPushFolder(files)
    ElMessage.success(result.message)
    if (result.errors?.length) {
      const preview = result.errors.slice(0, 3).join('；')
      const more = result.errors.length > 3 ? ` 等 ${result.errors.length} 条` : ''
      ElMessage.warning(`导入提示：${preview}${more}`)
    }
    await loadMeta(true)
    page.value = 1
    await loadDashboard()
  } catch (error) {
    ElMessage.error(`导入失败：${(error as Error).message}`)
  } finally {
    importing.value = false
  }
}

// ----------------------------- 广告组明细弹窗 -----------------------------
const detailVisible = ref(false)
const detailTarget = ref<AdMonitorProductRow | null>(null)
const detailRows = ref<AdGroupRow[]>([])
const detailTotal = ref(0)
const detailPage = ref(1)
const detailPageSize = ref(20)
const detailLoading = ref(false)
const detailError = ref('')

async function loadDetail() {
  const target = detailTarget.value
  if (!target) return
  detailLoading.value = true
  detailError.value = ''
  try {
    const params = filterParams()
    const result: AdGroupPage = await fetchAdGroupDetail({
      asin: target.asin,
      country: target.country,
      site: target.site,
      start: params.start,
      end: params.end,
      currency: target.currency || params.currency,
      portfolio: params.portfolio,
      page: detailPage.value,
      page_size: detailPageSize.value,
    })
    detailRows.value = result.rows ?? []
    detailTotal.value = result.total ?? 0
  } catch (error) {
    detailError.value = (error as Error).message
  } finally {
    detailLoading.value = false
  }
}

function openDetail(row: AdMonitorProductRow) {
  detailTarget.value = row
  detailPage.value = 1
  detailRows.value = []
  detailTotal.value = 0
  detailVisible.value = true
  loadDetail()
}

function handleDetailQuery() {
  loadDetail()
}

function handleDetailSizeChange() {
  detailPage.value = 1
  loadDetail()
}

onMounted(async () => {
  if (chartWrap.value) {
    resizeObserver = new ResizeObserver((entries) => {
      const width = entries[0]?.contentRect.width
      if (width && width > 0) chartWidth.value = width
    })
    resizeObserver.observe(chartWrap.value)
  }
  await initPage()
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
})
</script>

<template>
  <div class="ad-monitor-page" v-loading="loading">
    <el-alert
      v-if="errorMessage"
      :title="`加载失败：${errorMessage}`"
      type="error"
      show-icon
      :closable="false"
    />

    <div class="page-head">
      <div class="page-title-wrap">
        <h2 class="page-title">广告监控</h2>
        <span class="page-hint">按周／月查看各产品的广告表现，比率指标均为区间内数据汇总后重新计算</span>
      </div>
      <div class="page-actions">
        <input
          ref="folderInput"
          type="file"
          webkitdirectory
          multiple
          hidden
          @change="onFolderChange"
        />
        <el-tooltip
          content="选择每周商品推广表文件夹（xlsx/xls），按文件名日期 + 账号 + 广告组聚合入库"
          placement="bottom-end"
        >
          <el-button v-if="canWrite" type="primary" :loading="importing" @click="triggerImport">
            + 导入文件夹
          </el-button>
        </el-tooltip>
      </div>
    </div>

    <div class="filter-bar">
      <div class="mode-switch">
        <button type="button" :class="{ active: mode === 'week' }" @click="setMode('week')">按周</button>
        <button type="button" :class="{ active: mode === 'month' }" @click="setMode('month')">按月</button>
      </div>
      <el-date-picker
        v-model="dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        format="YYYY-MM-DD"
        range-separator="~"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        :clearable="false"
        class="date-range"
        @change="handleFilterChange"
      />
      <el-select
        v-model="currency"
        placeholder="币种"
        class="filter-select currency-select"
        @change="handleCurrencyChange"
      >
        <el-option label="全部币种" value="" />
        <el-option v-for="item in metaData.currencies" :key="item" :label="item" :value="item" />
      </el-select>
      <el-select
        v-model="portfolio"
        placeholder="全部广告组合"
        class="portfolio-select"
        @change="handleFilterChange"
      >
        <el-option label="全部广告组合" value="" />
        <el-option v-for="item in metaData.portfolios" :key="item" :label="item" :value="item" />
      </el-select>
      <div class="filter-right">
        <el-input
          v-model="search"
          placeholder="搜索 ASIN / 辅助列"
          clearable
          class="search-input"
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        />
        <el-button v-if="hasFilter" link type="primary" @click="handleReset">重置筛选</el-button>
      </div>
    </div>

    <div class="summary-grid">
      <div v-for="card in summaryCards" :key="card.label" class="summary-card">
        <div class="summary-label">{{ card.label }}</div>
        <div class="summary-value">{{ card.value }}</div>
      </div>
    </div>

    <div class="panel trend-panel">
      <div class="panel-head">
        <span class="panel-title">趋势（{{ mode === 'week' ? '周维度' : '月维度' }}）</span>
        <el-select v-model="trendMetric" size="small" class="metric-select">
          <el-option
            v-for="item in metricOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div ref="chartWrap" class="trend-chart">
        <svg
          v-if="chartData.points.length"
          :width="chartWidth"
          :height="chartHeight"
          :viewBox="`0 0 ${chartWidth} ${chartHeight}`"
        >
          <defs>
            <linearGradient id="trendFill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0%" stop-color="#409eff" stop-opacity="0.2" />
              <stop offset="100%" stop-color="#409eff" stop-opacity="0.02" />
            </linearGradient>
          </defs>
          <g v-for="tick in chartData.yTicks" :key="tick.label">
            <line
              :x1="chartData.padLeft"
              :x2="chartWidth - chartData.padRight"
              :y1="tick.y"
              :y2="tick.y"
              stroke="#ebeef5"
              stroke-width="1"
            />
            <text
              :x="chartData.padLeft - 10"
              :y="tick.y + 4"
              text-anchor="end"
              class="axis-label"
            >
              {{ tick.label }}
            </text>
          </g>
          <path v-if="chartData.points.length > 1" :d="chartData.areaPath" fill="url(#trendFill)" />
          <path
            v-if="chartData.points.length > 1"
            :d="chartData.linePath"
            fill="none"
            stroke="#409eff"
            stroke-width="2.2"
            stroke-linejoin="round"
            stroke-linecap="round"
          />
          <g v-for="(point, index) in chartData.points" :key="point.period">
            <line
              v-if="hoverIndex === index"
              :x1="point.x"
              :x2="point.x"
              :y1="chartData.padTop"
              :y2="chartData.plotBottom"
              stroke="#c6e2ff"
              stroke-width="1"
              stroke-dasharray="4 3"
            />
            <text
              v-if="showXLabel(index)"
              :x="point.x"
              :y="chartHeight - 10"
              text-anchor="middle"
              class="axis-label"
            >
              {{ xLabel(point.period) }}
            </text>
            <circle
              :cx="point.x"
              :cy="point.y"
              :r="hoverIndex === index ? 5 : 3.5"
              fill="#fff"
              stroke="#409eff"
              stroke-width="2"
            />
            <rect
              :x="point.x - chartData.bandHalf"
              :y="chartData.padTop"
              :width="chartData.bandHalf * 2"
              :height="chartData.plotHeight"
              fill="transparent"
              @mouseenter="hoverIndex = index"
              @mouseleave="hoverIndex = null"
            />
          </g>
          <g v-if="hoverPoint" :transform="`translate(${tooltip.x}, ${tooltip.y})`" pointer-events="none">
            <rect x="0" y="0" width="200" height="54" rx="6" fill="#fff" stroke="#e4e7ed" />
            <text x="12" y="21" class="tip-period">{{ periodLabel(hoverPoint.period) }}</text>
            <text x="12" y="41" class="tip-value">
              {{ activeMetricLabel }}：{{ formatMetricValue(hoverPoint.value) }}
            </text>
          </g>
        </svg>
        <div v-else class="chart-empty">所选条件下暂无趋势数据</div>
      </div>
    </div>

    <div class="panel detail-panel">
      <div class="panel-head">
        <span class="panel-title">产品广告明细</span>
      </div>
      <el-table
        v-if="rows.length"
        :data="rows"
        size="small"
        class="ad-table"
        header-cell-class-name="ad-th"
      >
        <el-table-column label="产品" min-width="230" fixed="left">
          <template #default="{ row }">
            <div class="product-cell" :title="row.sellerSku ? `SKU：${row.sellerSku}` : ''">
              <div class="product-title">{{ row.asin }}·{{ row.country }}</div>
              <div class="product-sub">{{ row.productName || '—' }} · {{ row.site || '—' }}</div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="currency" label="币种" width="76">
          <template #default="{ row }">
            <span v-if="row.currency">{{ row.currency }}</span>
            <span v-else class="cell-empty">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="impressions" label="展示量" width="104" align="right">
          <template #default="{ row }">{{ formatInt(row.impressions) }}</template>
        </el-table-column>
        <el-table-column prop="clicks" label="点击量" width="86" align="right">
          <template #default="{ row }">{{ formatInt(row.clicks) }}</template>
        </el-table-column>
        <el-table-column label="CTR" width="96" align="right">
          <template #default="{ row }">{{ ratioPercent(row.clicks, row.impressions) }}</template>
        </el-table-column>
        <el-table-column label="CPC" width="90" align="right">
          <template #default="{ row }">{{ ratioMoney(row.spend, row.clicks) }}</template>
        </el-table-column>
        <el-table-column prop="spend" label="花费" width="100" align="right">
          <template #default="{ row }">{{ formatMoney(row.spend) }}</template>
        </el-table-column>
        <el-table-column prop="sales7d" label="7天总销售额" width="124" align="right">
          <template #default="{ row }">{{ formatMoney(row.sales7d) }}</template>
        </el-table-column>
        <el-table-column prop="units7d" label="7天总订单" width="104" align="right">
          <template #default="{ row }">{{ formatInt(row.units7d) }}</template>
        </el-table-column>
        <el-table-column label="ACOS" width="92" align="right">
          <template #default="{ row }">{{ ratioPercent(row.spend, row.sales7d) }}</template>
        </el-table-column>
        <el-table-column label="转化率" width="92" align="right">
          <template #default="{ row }">{{ ratioPercent(row.units7d, row.clicks) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">广告组明细</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-else-if="!loading" class="empty-hint">
        所选条件下暂无基本链接广告数据。可在右上角点击「导入文件夹」选择每周「商品推广表」文件夹（读取全部
        Excel，按文件名日期 + 账号 + 广告组名称聚合入库）。
      </div>

      <div v-if="rows.length || total > 0" class="pager">
        <span class="pager-total">共 {{ formatInt(total) }} 条</span>
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[20, 50, 100]"
          layout="sizes, prev, pager, next"
          background
          @current-change="loadDashboard"
          @size-change="handleQuery"
        />
      </div>
    </div>

    <el-dialog
      v-model="detailVisible"
      :title="`广告组明细 · ${detailTarget?.asin ?? ''} · ${detailTarget?.country ?? ''}`"
      width="min(1240px, 94vw)"
      top="6vh"
      destroy-on-close
    >
      <div v-if="detailTarget" class="dialog-sub">
        {{ detailTarget.productName || '—' }} · 站点账号 {{ detailTarget.site || '—' }} ·
        {{ detailTarget.currency || '—' }}
      </div>
      <el-alert
        v-if="detailError"
        :title="`加载失败：${detailError}`"
        type="error"
        show-icon
        :closable="false"
        class="detail-alert"
      />
      <el-table
        v-loading="detailLoading"
        :data="detailRows"
        size="small"
        class="ad-table"
        header-cell-class-name="ad-th"
        max-height="480"
      >
        <el-table-column prop="portfolioName" label="广告组合" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.portfolioName">{{ row.portfolioName }}</span>
            <span v-else class="cell-empty">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="campaignName" label="广告活动" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.campaignName">{{ row.campaignName }}</span>
            <span v-else class="cell-empty">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="adGroupName" label="广告组" min-width="240" show-overflow-tooltip />
        <el-table-column prop="currency" label="币种" width="72">
          <template #default="{ row }">
            <span v-if="row.currency">{{ row.currency }}</span>
            <span v-else class="cell-empty">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="impressions" label="展示量" width="96" align="right">
          <template #default="{ row }">{{ formatInt(row.impressions) }}</template>
        </el-table-column>
        <el-table-column prop="clicks" label="点击量" width="82" align="right">
          <template #default="{ row }">{{ formatInt(row.clicks) }}</template>
        </el-table-column>
        <el-table-column label="CTR" width="88" align="right">
          <template #default="{ row }">{{ ratioPercent(row.clicks, row.impressions) }}</template>
        </el-table-column>
        <el-table-column label="CPC" width="82" align="right">
          <template #default="{ row }">{{ ratioMoney(row.spend, row.clicks) }}</template>
        </el-table-column>
        <el-table-column prop="spend" label="花费" width="92" align="right">
          <template #default="{ row }">{{ formatMoney(row.spend) }}</template>
        </el-table-column>
        <el-table-column prop="sales7d" label="7天销售额" width="110" align="right">
          <template #default="{ row }">{{ formatMoney(row.sales7d) }}</template>
        </el-table-column>
        <el-table-column prop="units7d" label="7天订单" width="92" align="right">
          <template #default="{ row }">{{ formatInt(row.units7d) }}</template>
        </el-table-column>
        <el-table-column label="ACOS" width="88" align="right">
          <template #default="{ row }">{{ ratioPercent(row.spend, row.sales7d) }}</template>
        </el-table-column>
      </el-table>
      <div v-if="detailRows.length || detailTotal > 0" class="pager dialog-pager">
        <span class="pager-total">共 {{ formatInt(detailTotal) }} 条</span>
        <el-pagination
          v-model:current-page="detailPage"
          v-model:page-size="detailPageSize"
          :total="detailTotal"
          :page-sizes="[20, 50, 100]"
          layout="sizes, prev, pager, next"
          background
          @current-change="handleDetailQuery"
          @size-change="handleDetailSizeChange"
        />
      </div>
      <div v-else-if="!detailLoading" class="empty-hint dialog-empty">该产品暂无广告组明细数据</div>
    </el-dialog>
  </div>
</template>

<style scoped>
.ad-monitor-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px 20px 20px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.page-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.page-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #303133;
}

.page-hint {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}

.page-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 12px;
  background: #f9fafc;
  border: 1px solid #eef1f6;
  border-radius: 6px;
}

.mode-switch {
  display: inline-flex;
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  overflow: hidden;
  background: #fff;
}

.mode-switch button {
  border: none;
  background: #fff;
  color: #606266;
  font-size: 12px;
  padding: 6px 12px;
  cursor: pointer;
  line-height: 1.4;
}

.mode-switch button + button {
  border-left: 1px solid #dcdfe6;
}

.mode-switch button.active {
  background: #409eff;
  color: #fff;
}

.date-range {
  width: 250px !important;
}

.filter-select {
  width: 150px;
}

.portfolio-select {
  width: 230px;
}

.filter-right {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 8px;
}

.search-input {
  width: 240px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 10px;
}

.summary-card {
  background: #f7f9fc;
  border: 1px solid #eef1f6;
  border-radius: 6px;
  padding: 10px 14px;
}

.summary-label {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}

.summary-value {
  margin-top: 4px;
  font-size: 19px;
  font-weight: 600;
  color: #303133;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.panel {
  border: 1px solid #eef1f6;
  border-radius: 6px;
  padding: 12px 14px;
  background: #fff;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

.metric-select {
  width: 140px;
}

.trend-chart {
  width: 100%;
  min-height: 220px;
}

.trend-chart svg {
  display: block;
}

.axis-label {
  font-size: 11px;
  fill: #909399;
}

.tip-period {
  font-size: 12px;
  fill: #606266;
}

.tip-value {
  font-size: 12px;
  font-weight: 600;
  fill: #303133;
}

.chart-empty {
  height: 220px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  color: #909399;
}

.ad-table :deep(.cell) {
  font-size: 13px;
}

.ad-table :deep(.ad-th) {
  background: #f7f8fa;
  color: #303133;
  font-weight: 600;
}

.product-cell {
  line-height: 1.35;
}

.product-title {
  font-weight: 600;
  color: #303133;
}

.product-sub {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
}

.cell-empty {
  color: #c8ccd4;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 12px;
}

.pager-total {
  font-size: 12px;
  color: #909399;
}

.empty-hint {
  margin: 0;
  padding: 36px 16px;
  text-align: center;
  font-size: 13px;
  color: #909399;
  background: #fafcff;
  border-radius: 6px;
  line-height: 1.7;
}

.dialog-sub {
  font-size: 12px;
  color: #909399;
  margin: -6px 0 10px;
}

.detail-alert {
  margin-bottom: 10px;
}

.dialog-pager {
  margin-top: 12px;
}

.dialog-empty {
  padding: 24px 16px;
}

@media (max-width: 1200px) {
  .summary-grid {
    grid-template-columns: repeat(5, minmax(110px, 1fr));
    overflow-x: auto;
  }
}
</style>
