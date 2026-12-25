<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchOperations } from '@/api/basic'
import { fetchDayData } from '@/api/daydata'
import { fetchOrderOverview } from '@/api/order'
import type { OrderOverview } from '@/types/business'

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
const dayDate = ref('')

const orderOverview = ref<OrderOverview | null>(null)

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
  {
    key: 'day',
    label: '日跟进风险项',
    cards: [
      { key: 'risk_count', label: '风险项', hint: '价格变化或购物车无', view: '/day-data', metric: 'risk', value: 0 },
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

async function loadOverview() {
  loading.value = true
  errorMessage.value = ''
  try {
    const [day, order] = await Promise.all([
      fetchDayData({ page: 1, page_size: 1, metric: 'all' }),
      fetchOrderOverview(),
    ])
    orderOverview.value = order
    Object.assign(summary, {
      ...(day.summary ?? {}),
      yesterday_orders: order.yesterday_orders ?? 0,
      yesterday_sales: order.yesterday_sales ?? 0,
      this_week_sales: order.this_week_sales ?? 0,
      last_week_sales: order.last_week_sales ?? 0,
      last_month_sales: order.last_month_sales ?? 0,
      this_month_sales: order.this_month_sales ?? 0,
    })
    dayDate.value = day.date || ''
    sections.forEach((section) =>
      section.cards.forEach((card) => {
        card.value = summary[card.key] ?? 0
      }),
    )
    loaded.value = true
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
  // 预热运营下拉选项，避免进入基本信息页时再等待
  fetchOperations().catch(() => undefined)
})
</script>

<template>
  <div class="overview-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`数据概览加载失败：${errorMessage}`" type="error" show-icon :closable="false" class="error" />

    <div class="overview-toolbar">
      <span class="caption">点击卡片可跳转到对应列表并带上筛选条件</span>
      <el-button type="primary" plain size="small" @click="loadOverview">刷新数据概览</el-button>
    </div>

    <section v-for="section in sections" :key="section.key" class="section">
      <div class="section-heading">
        <h2>{{ section.label }}</h2>
        <span v-if="section.key === 'day' && dayDate" class="section-meta">数据日期：{{ dayDate }}</span>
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

    <div v-if="loaded && !loading" class="footnote">数据来自订单表与日数据汇总字段。</div>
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

.card-day {
  border-left-color: #d03050;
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

.stale-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #b26a00;
}
</style>