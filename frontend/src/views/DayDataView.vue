<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { fetchDayData, fetchDayTrend } from '@/api/daydata'
import { request } from '@/api/http'
import type { DayRow, DayTag, DayTrend } from '@/api/daydata'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const auth = useAuthStore()

const metricCards = [
  { key: 'risk_count', metric: 'risk', label: '风险项', hint: '价格变化或购物车无' },
  { key: 'attention_count', metric: 'attention', label: '关注项', hint: '排名、星级、评论或数据缺失' },
]

const filterChips = [
  { metric: 'price_changed', label: '价格变化' },
  { metric: 'rank_up', label: '排名上升' },
  { metric: 'star_down', label: '星级下降' },
  { metric: 'reviews_down', label: '评论下降' },
  { metric: 'missing', label: '缺失数据' },
]

const tagColorClass: Record<string, string> = {
  red: 'tag-red',
  blue: 'tag-blue',
  yellow: 'tag-yellow',
  green: 'tag-green',
  purple: 'tag-purple',
  gray: 'tag-gray',
}

const rows = ref<DayRow[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')

const search = ref('')
const operation = ref('')
const dayDate = ref('')
const latestDate = ref('')
const metric = ref('all')
const operationOptions = ref<string[]>([])
const summary = reactive<Record<string, number>>({
  risk_count: 0,
  attention_count: 0,
  price_changed: 0,
  rank_up: 0,
  star_down: 0,
  reviews_down: 0,
  missing: 0,
  buy_box_missing: 0,
  comparison_available: 0,
})

const detailVisible = ref(false)
const detailRow = ref<DayRow | null>(null)
const trendLoading = ref(false)
const trendError = ref('')
const trend = ref<DayTrend | null>(null)
const selectedMetrics = ref<string[]>(['price', 'bsr', 'reviews', 'star'])

let searchTimer: number | undefined

const trendSeries = [
  { key: 'price', label: '价格', color: '#147d92', axis: 'left' as const, decimals: 2 },
  { key: 'bsr', label: 'BSR', color: '#d46a00', axis: 'right' as const, decimals: 0 },
  { key: 'reviews', label: '评论数', color: '#7a4dd8', axis: 'right' as const, decimals: 0 },
  { key: 'star', label: '星级', color: '#2e9b53', axis: 'left' as const, decimals: 1 },
]

const scopeHint = computed(() =>
  auth.dataScopeRestricted ? `数据范围：仅本人（${auth.dataScopeOperation}）` : '',
)

/** 折线图几何：左侧价格/星级，右侧 BSR/评论，双轴独立缩放。 */
const chart = computed(() => {
  const points = trend.value?.points ?? []
  if (!points.length) return null
  const width = 720
  const height = 300
  const padding = { top: 24, right: 64, bottom: 34, left: 52 }
  const plotWidth = width - padding.left - padding.right
  const plotHeight = height - padding.top - padding.bottom

  const series = trendSeries.filter((item) => selectedMetrics.value.includes(item.key))
  const values = (key: string) =>
    points.map((point) => {
      const raw = (point as unknown as Record<string, number | null | undefined>)[`${key}_value`]
      return typeof raw === 'number' && Number.isFinite(raw) ? raw : null
    })
  const axisValues = (axis: 'left' | 'right') =>
    series.filter((item) => item.axis === axis).flatMap((item) => values(item.key)).filter((v): v is number => v !== null)

  const range = (list: number[]) => {
    if (!list.length) return { min: 0, max: 1 }
    const min = Math.min(...list)
    const max = Math.max(...list)
    if (min === max) {
      const offset = min === 0 ? 1 : Math.abs(min) * 0.12 || 1
      return { min: min - offset, max: max + offset }
    }
    const offset = (max - min) * 0.12
    return { min: min - offset, max: max + offset }
  }

  const left = range(axisValues('left'))
  const right = range(axisValues('right'))
  const xAt = (index: number) => (points.length <= 1
    ? padding.left + plotWidth / 2
    : padding.left + (index * plotWidth) / (points.length - 1))
  const yAt = (value: number | null, axis: 'left' | 'right') => {
    if (value === null) return null
    const { min, max } = axis === 'left' ? left : right
    if (max === min) return padding.top + plotHeight / 2
    return padding.top + plotHeight - ((value - min) / (max - min)) * plotHeight
  }

  const lines = series.map((item) => {
    let path = ''
    let active = false
    values(item.key).forEach((value, index) => {
      const y = yAt(value, item.axis)
      if (y === null) {
        active = false
        return
      }
      path += `${active ? ' L' : 'M'} ${xAt(index).toFixed(2)} ${y.toFixed(2)}`
      active = true
    })
    return {
      ...item,
      path,
      dots: values(item.key)
        .map((value, index) => {
          const y = yAt(value, item.axis)
          if (y === null) return null
          const tip = `${points[index].count_day}\n${series
            .map((s) => {
              const raw = (points[index] as unknown as Record<string, number | null | undefined>)[`${s.key}_value`]
              return `${s.label}：${typeof raw === 'number' ? Number(raw).toFixed(s.decimals) : '无'}`
            })
            .join('\n')}`
          return { cx: xAt(index), cy: y, tip, key: `${item.key}-${index}` }
        })
        .filter((dot): dot is { cx: number; cy: number; tip: string; key: string } => dot !== null),
    }
  })

  const ticks = (axis: 'left' | 'right', decimals: number) => {
    const { min, max } = axis === 'left' ? left : right
    return Array.from({ length: 4 }, (_, index) => {
      const value = min + ((max - min) * index) / 3
      return { value: value.toFixed(decimals), y: yAt(value, axis) ?? padding.top }
    })
  }

  return {
    width,
    height,
    padding,
    plotHeight,
    lines,
    leftTicks: ticks('left', 2),
    rightTicks: ticks('right', 0),
    labels: points.map((point, index) => ({ x: xAt(index), text: point.count_day.slice(5) })),
    baseline: padding.top + plotHeight,
  }
})

function tagClass(tag: DayTag) {
  return tagColorClass[tag.color] ?? 'tag-gray'
}

function dealClass(type: string) {
  return ({ price_discount: 'tag-yellow', coupon: 'tag-red', promotion: 'tag-orange' } as Record<string, string>)[type] ?? 'tag-gray'
}

function display(value: unknown) {
  const text = String(value ?? '').trim()
  return text === '' ? '暂无' : text
}

async function loadDayData() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchDayData({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      operation: operation.value,
      date: dayDate.value,
      metric: metric.value,
    })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
    dayDate.value = result.date || dayDate.value
    latestDate.value = result.latest_date || ''
    metric.value = result.metric || 'all'
    Object.assign(summary, {
      risk_count: 0, attention_count: 0, price_changed: 0, rank_up: 0,
      star_down: 0, reviews_down: 0, missing: 0, buy_box_missing: 0, comparison_available: 0,
    }, result.summary ?? {})
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function loadOperations() {
  try {
    const result = await request<{ operations: string[] }>({ url: '/api/basic-info/operations', method: 'get' })
    operationOptions.value = result.operations ?? []
  } catch {
    operationOptions.value = []
  }
}

function scheduleSearch() {
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    page.value = 1
    loadDayData()
  }, 280)
}

function setMetric(next: string) {
  metric.value = metric.value === next ? 'all' : next
  page.value = 1
  loadDayData()
}

function clearFilters() {
  search.value = ''
  operation.value = ''
  metric.value = 'all'
  page.value = 1
  loadDayData()
}

function changeDate() {
  page.value = 1
  metric.value = 'all'
  loadDayData()
}

function changePageSize() {
  page.value = 1
  loadDayData()
}

async function openDetail(row: DayRow) {
  detailRow.value = row
  detailVisible.value = true
  trend.value = null
  trendError.value = ''
  selectedMetrics.value = trendSeries.map((item) => item.key)
  trendLoading.value = true
  try {
    trend.value = await fetchDayTrend({ data_id: row.data_id, end_date: row.count_day })
  } catch (error) {
    trendError.value = (error as Error).message
  } finally {
    trendLoading.value = false
  }
}

function toggleMetric(key: string) {
  selectedMetrics.value = selectedMetrics.value.includes(key)
    ? selectedMetrics.value.filter((item) => item !== key)
    : [...selectedMetrics.value, key]
}

onMounted(async () => {
  const queryMetric = String(route.query.metric ?? '')
  if (['risk', 'attention', 'price_changed', 'rank_up', 'star_down', 'reviews_down', 'missing'].includes(queryMetric)) {
    metric.value = queryMetric
  }
  await Promise.all([loadOperations(), loadDayData()])
})
</script>

<template>
  <div class="day-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <span class="label">日期</span>
          <el-date-picker v-model="dayDate" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" class="date-picker" @change="changeDate" />
          <el-input v-model="search" placeholder="搜索产品、ASIN、国家或标签…" clearable class="search-input" @input="scheduleSearch" @clear="clearFilters" />
          <el-select v-model="operation" placeholder="全部运营" clearable class="operation-select" @change="page = 1; loadDayData()">
            <el-option v-for="item in operationOptions" :key="item" :label="item" :value="item" />
          </el-select>
          <el-button v-if="search || operation || metric !== 'all'" plain @click="clearFilters">清除筛选</el-button>
        </div>
        <div class="toolbar-right">
          <span v-if="scopeHint" class="scope-hint">{{ scopeHint }}</span>
          <span v-if="latestDate" class="caption">最新数据日：{{ latestDate }}</span>
          <el-button plain :loading="loading" @click="loadDayData">刷新列表</el-button>
        </div>
      </div>

      <div class="metric-row">
        <button
          v-for="card in metricCards"
          :key="card.key"
          type="button"
          class="metric-chip"
          :class="{ active: metric === card.metric }"
          :title="card.hint"
          @click="setMetric(card.metric)"
        >
          <span>{{ card.label }}</span>
          <strong>{{ summary[card.key] ?? 0 }}</strong>
        </button>
        <span class="divider"></span>
        <button
          v-for="chip in filterChips"
          :key="chip.metric"
          type="button"
          class="metric-chip small"
          :class="{ active: metric === chip.metric }"
          @click="setMetric(chip.metric)"
        >
          <span>{{ chip.label }}</span>
          <strong>{{ summary[chip.metric] ?? 0 }}</strong>
        </button>
      </div>

      <el-alert v-if="errorMessage" :title="`日数据加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe height="calc(100vh - 350px)" class="day-table">
        <el-table-column prop="id" label="ID" width="76" />
        <el-table-column label="产品" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ display(row.name) }}</template>
        </el-table-column>
        <el-table-column prop="operation" label="运营" width="84" />
        <el-table-column label="标签" min-width="200">
          <template #default="{ row }">
            <span v-if="row.tags?.length" class="tag-list">
              <span v-for="tag in row.tags" :key="tag.key" class="day-tag" :class="tagClass(tag)">{{ tag.label }}</span>
            </span>
            <span v-else class="muted">暂无</span>
          </template>
        </el-table-column>
        <el-table-column label="活动" min-width="150">
          <template #default="{ row }">
            <span v-if="row.deal?.length" class="tag-list">
              <span v-for="(deal, index) in row.deal" :key="`${deal.type}-${index}`" class="day-tag" :class="dealClass(deal.type)">{{ deal.label }}</span>
            </span>
            <span v-else class="muted">暂无</span>
          </template>
        </el-table-column>
        <el-table-column label="链接" width="72">
          <template #default="{ row }">
            <a v-if="row.link" :href="row.link" target="_blank" rel="noopener noreferrer" class="link">打开</a>
            <span v-else class="muted">暂无</span>
          </template>
        </el-table-column>
        <el-table-column label="图床" width="66">
          <template #default="{ row }">
            <el-image v-if="row.picture" :src="row.picture" :preview-src-list="[row.picture]" fit="cover" class="thumb" preview-teleported>
              <template #error><span class="thumb-error">×</span></template>
            </el-image>
            <span v-else class="muted">暂无</span>
          </template>
        </el-table-column>
        <el-table-column prop="country_name" label="国家" width="82" />
        <el-table-column label="Buy Box" width="88">
          <template #default="{ row }">
            <span class="buybox" :class="row.buy_box === '1' ? 'yes' : (row.buy_box === '0' ? 'no' : 'unknown')">
              {{ row.buy_box === '1' ? '有' : (row.buy_box === '0' ? '无' : '未知') }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="价格" width="96">
          <template #default="{ row }">{{ display(row.price) }}</template>
        </el-table-column>
        <el-table-column label="星级" width="80">
          <template #default="{ row }">{{ display(row.star) }}</template>
        </el-table-column>
        <el-table-column label="评论" width="86">
          <template #default="{ row }">{{ display(row.reviews) }}</template>
        </el-table-column>
        <el-table-column label="BSR" width="90">
          <template #default="{ row }">{{ display(row.bsr) }}</template>
        </el-table-column>
        <el-table-column label="跟卖数量" width="96">
          <template #default="{ row }">{{ display(row.follow_sale) }}</template>
        </el-table-column>
        <el-table-column label="库存" width="80">
          <template #default="{ row }">{{ display(row.inventory) }}</template>
        </el-table-column>
        <el-table-column prop="count_day" label="日期" width="106" />
        <el-table-column label="操作" width="92" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">查看详情</el-button>
          </template>
        </el-table-column>
        <template #empty>当前日期没有日数据</template>
      </el-table>

      <div class="pagination">
        <span class="pagination-info">总数：{{ total }} 条 · 第 {{ page }} / {{ totalPages }} 页</span>
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :page-sizes="[50, 100, 200]"
          :total="total"
          layout="sizes, prev, pager, next"
          background
          @size-change="changePageSize"
          @current-change="loadDayData"
        />
      </div>
    </el-card>

    <el-dialog v-model="detailVisible" :title="`日数据详情 · ${detailRow?.name || detailRow?.asin || ''}`" width="960px" append-to-body>
      <div v-if="detailRow" class="detail-head">
        <span class="detail-meta">运营：{{ display(detailRow.operation) }}</span>
        <span class="detail-meta">ASIN：{{ display(detailRow.asin) }}</span>
        <span class="detail-meta">国家：{{ display(detailRow.country_name) }}</span>
        <span class="detail-meta">日期：{{ detailRow.count_day }}</span>
        <span v-if="detailRow.tags?.length" class="tag-list">
          <span v-for="tag in detailRow.tags" :key="tag.key" class="day-tag" :class="tagClass(tag)">{{ tag.label }}</span>
        </span>
      </div>

      <div class="trend-head">
        <span class="trend-title">近 7 天趋势</span>
        <div class="trend-switch">
          <el-check-tag
            v-for="item in trendSeries"
            :key="item.key"
            :checked="selectedMetrics.includes(item.key)"
            @change="toggleMetric(item.key)"
          >
            <span class="dot" :style="{ background: item.color }"></span>{{ item.label }}
          </el-check-tag>
        </div>
      </div>

      <el-alert v-if="trendError" :title="`趋势数据加载失败：${trendError}`" type="error" show-icon :closable="false" class="dialog-error" />

      <div v-loading="trendLoading" class="trend-box">
        <svg v-if="chart" :viewBox="`0 0 ${chart.width} ${chart.height}`" class="trend-chart" role="img" aria-label="近 7 天趋势">
          <rect x="0" y="0" :width="chart.width" :height="chart.height" fill="#fff" />
          <g v-for="tick in chart.leftTicks" :key="`l-${tick.value}`">
            <line :x1="chart.padding.left" :y1="tick.y" :x2="chart.width - chart.padding.right" :y2="tick.y" stroke="#eef2f3" />
            <text :x="chart.padding.left - 8" :y="tick.y + 4" text-anchor="end" fill="#73808c" font-size="11">{{ tick.value }}</text>
          </g>
          <g v-for="tick in chart.rightTicks" :key="`r-${tick.value}`">
            <text :x="chart.width - chart.padding.right + 8" :y="tick.y + 4" text-anchor="start" fill="#73808c" font-size="11">{{ tick.value }}</text>
          </g>
          <line :x1="chart.padding.left" :y1="chart.padding.top" :x2="chart.padding.left" :y2="chart.baseline" stroke="#dfe6e8" />
          <line :x1="chart.width - chart.padding.right" :y1="chart.padding.top" :x2="chart.width - chart.padding.right" :y2="chart.baseline" stroke="#dfe6e8" />
          <line :x1="chart.padding.left" :y1="chart.baseline" :x2="chart.width - chart.padding.right" :y2="chart.baseline" stroke="#dfe6e8" />
          <text v-for="label in chart.labels" :key="label.text" :x="label.x" :y="chart.height - 12" text-anchor="middle" fill="#73808c" font-size="11">{{ label.text }}</text>
          <g v-for="line in chart.lines" :key="line.key">
            <path v-if="line.path" :d="line.path" fill="none" :stroke="line.color" stroke-width="2.2" stroke-linejoin="round" stroke-linecap="round" />
            <circle v-for="dot in line.dots" :key="dot.key" :cx="dot.cx" :cy="dot.cy" r="4.5" :fill="line.color" stroke="#fff" stroke-width="1.5">
              <title>{{ dot.tip }}</title>
            </circle>
          </g>
        </svg>
        <div v-else-if="!trendLoading && !trendError" class="trend-empty">暂无趋势数据</div>
      </div>

      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.panel :deep(.el-card__body) {
  padding: 14px 16px 8px;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.label {
  font-size: 13px;
  color: #606266;
}

.date-picker {
  width: 150px;
}

.search-input {
  width: 260px;
}

.operation-select {
  width: 140px;
}

.caption {
  font-size: 12px;
  color: #909399;
}

.scope-hint {
  font-size: 12px;
  color: #b26a00;
}

.metric-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

.divider {
  width: 1px;
  height: 18px;
  background: #e4e7ed;
}

.metric-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 5px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 14px;
  background: #fff;
  color: #606266;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.metric-chip strong {
  color: #2f6fed;
  font-size: 13px;
}

.metric-chip.small {
  padding: 3px 10px;
}

.metric-chip.active {
  border-color: #2f6fed;
  background: #ecf3ff;
  color: #2f6fed;
}

.tag-list {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
}

.day-tag {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 12px;
  line-height: 18px;
  border: 1px solid transparent;
}

.tag-red { color: #c45656; background: #fef0f0; border-color: #fbc4c4; }
.tag-blue { color: #2f6fed; background: #ecf3ff; border-color: #c6dbff; }
.tag-yellow { color: #b88230; background: #fdf6ec; border-color: #f5dab1; }
.tag-green { color: #3a8f5c; background: #eefaf3; border-color: #b7e3c9; }
.tag-purple { color: #7a4dd8; background: #f3eeff; border-color: #d9c9ff; }
.tag-gray { color: #909399; background: #f4f4f5; border-color: #e0e0e2; }
.tag-orange { color: #d46a00; background: #fdf1e5; border-color: #f6cf9f; }

.muted {
  color: #c0c4cc;
}

.link {
  color: #2f6fed;
  text-decoration: none;
}

.thumb {
  width: 38px;
  height: 38px;
  border-radius: 4px;
}

.thumb-error {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: #c0c4cc;
}

.buybox.yes { color: #12a150; }
.buybox.no { color: #d03050; }
.buybox.unknown { color: #c0c4cc; }

.pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0 4px;
  flex-wrap: wrap;
}

.pagination-info {
  font-size: 12px;
  color: #909399;
}

.detail-head {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.detail-meta {
  font-size: 12px;
  color: #606266;
}

.trend-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}

.trend-title {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.trend-switch {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.trend-switch .dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 5px;
}

.trend-box {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 8px;
  min-height: 200px;
}

.trend-chart {
  width: 100%;
  height: auto;
  display: block;
}

.trend-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 180px;
  color: #c0c4cc;
  font-size: 13px;
}

.dialog-error {
  margin-bottom: 10px;
}
</style>