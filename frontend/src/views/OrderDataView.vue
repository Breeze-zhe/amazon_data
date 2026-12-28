<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchOrderData, fetchOrderFilters, fetchOrderHistory, importOrderExcel } from '@/api/order'
import { useAuthStore } from '@/stores/auth'
import { clearParetoCache } from '@/utils/paretoCache'
import { clearWeekRatioCache } from '@/utils/weekRatioCache'
import type { OrderDailyOperation, OrderHistory, Row } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<Row[]>([])
const dates = ref<string[]>([])
const latestDay = ref<string | null>(null)
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')

const operation = ref('')
const site = ref('')
const asin = ref('')
const operations = ref<string[]>([])
const sites = ref<string[]>([])

const importing = ref(false)
const importMessage = ref('')
const importError = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)

const chartVisible = ref(false)
const chartRow = ref<Row | null>(null)
const chartStart = ref('')
const chartEnd = ref('')
const chartResult = ref<OrderHistory | null>(null)
const chartLoading = ref(false)
const chartError = ref('')

let searchTimer: number | undefined

/* ---------------- 图表几何（与旧系统一致的分档与缩放） ---------------- */
const chartGeometry = computed(() => {
  const points = chartResult.value?.points ?? []
  const maximum = points.reduce((max, point) => Math.max(max, point.quantity), 0)
  const rawStep = Math.max(1, maximum / 4)
  const magnitude = 10 ** Math.floor(Math.log10(rawStep))
  const step = ([1, 2, 5, 10].find((value) => value * magnitude >= rawStep) as number) * magnitude
  const width = Math.max(880, 80 + points.length * 32)
  const spacing = (width - 80) / Math.max(1, points.length)
  const plotHeight = 220
  return {
    width,
    ticks: Array.from({ length: 5 }, (_, index) => ({ value: index * step, y: 260 - index * 55 })),
    bars: points.map((point, index) => {
      const height = (point.quantity / (4 * step)) * plotHeight
      return {
        ...point,
        x: 56 + (index + 0.5) * spacing,
        y: 260 - height,
        height,
        width: Math.min(24, spacing * 0.65),
        label: index % 5 === 0 ? point.date.slice(5) : '',
      }
    }),
  }
})

const chartTotal = computed(() => chartResult.value?.total_orders ?? 0)

function operationTooltip(items: OrderDailyOperation[] | undefined) {
  return (items ?? []).map((item) => `${item.operation_type}：${item.remark}`).join('\n')
}

async function loadOrderData() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchOrderData({
      page: page.value,
      page_size: pageSize.value,
      operation: operation.value,
      asin: asin.value,
      country_name: site.value,
    })
    rows.value = result.rows
    dates.value = result.dates
    latestDay.value = result.latest_day
    total.value = result.total
    totalPages.value = result.total_pages
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function loadFilters() {
  try {
    const result = await fetchOrderFilters()
    operations.value = result.operations ?? []
    sites.value = result.sites ?? []
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function scheduleSearch() {
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    page.value = 1
    loadOrderData()
  }, 300)
}

function clearFilters() {
  operation.value = ''
  site.value = ''
  asin.value = ''
  page.value = 1
  loadOrderData()
}

function changePageSize() {
  page.value = 1
  loadOrderData()
}

function triggerImport() {
  if (importing.value) return
  fileInput.value?.click()
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || importing.value) return
  importMessage.value = ''
  importError.value = false
  if (!file.name.toLowerCase().endsWith('.xlsx')) {
    importMessage.value = '请选择 .xlsx 订单文件'
    importError.value = true
    input.value = ''
    return
  }
  importing.value = true
  try {
    const result = await importOrderExcel(file)
    const stats = result.stats
    importMessage.value = `导入完成：读取 ${stats.input_rows} 条订单，导入 ${stats.inserted_rows} 条，替换旧记录 ${stats.replaced_rows} 条，跳过无法匹配 ${stats.skipped_rows} 条（国家无法识别 ${stats.skipped_country_rows} 条、基本信息表未匹配 ${stats.unmatched_rows} 条）；日期 ${stats.date_start} 至 ${stats.date_end}。`
    // 订单已更新：清空产品帕累托与周度环比缓存，下次进入数据概览重新请求并缓存
    clearParetoCache()
    clearWeekRatioCache()
    page.value = 1
    await Promise.all([loadOrderData(), loadFilters()])
  } catch (error) {
    importMessage.value = `导入失败：${(error as Error).message}`
    importError.value = true
  } finally {
    importing.value = false
    input.value = ''
  }
}

async function openChart(row: Row) {
  chartRow.value = row
  chartVisible.value = true
  chartStart.value = ''
  chartEnd.value = ''
  chartResult.value = null
  chartError.value = ''
  await loadChart(true)
}

async function loadChart(useDefault = false) {
  if (!chartRow.value) return
  chartError.value = ''
  if (!useDefault && (!chartStart.value || !chartEnd.value || chartStart.value > chartEnd.value)) {
    chartError.value = '请选择有效的开始、结束日期，且开始日期不能晚于结束日期'
    return
  }
  const key = String(chartRow.value.asin_country || '').trim()
  if (!key) {
    chartError.value = '该商品缺少 ASIN+国家，无法查询订单'
    return
  }
  chartLoading.value = true
  try {
    const params = useDefault ? { asin_country: key } : { asin_country: key, start_date: chartStart.value, end_date: chartEnd.value }
    const result = await fetchOrderHistory(params)
    chartResult.value = result
    chartStart.value = result.start_date ?? ''
    chartEnd.value = result.end_date ?? ''
  } catch (error) {
    chartError.value = (error as Error).message
  } finally {
    chartLoading.value = false
  }
}

onMounted(async () => {
  await Promise.all([loadOrderData(), loadFilters()])
})
</script>

<template>
  <div class="order-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-select v-model="operation" placeholder="全部运营" clearable class="filter-select" @change="page = 1; loadOrderData()">
            <el-option v-for="item in operations" :key="item" :label="item" :value="item" />
          </el-select>
          <el-select v-model="site" placeholder="全部站点" clearable class="filter-select" @change="page = 1; loadOrderData()">
            <el-option v-for="item in sites" :key="item" :label="item" :value="item" />
          </el-select>
          <el-input v-model="asin" placeholder="ASIN 模糊匹配" clearable class="asin-input" @input="scheduleSearch" @clear="clearFilters" />
          <el-button plain @click="clearFilters">清除筛选</el-button>
          <span v-if="latestDay" class="caption">最新订单日：{{ latestDay }}</span>
          <span v-if="auth.dataScopeRestricted" class="scope-hint">数据范围：仅本人（{{ auth.dataScopeOperation }}）</span>
        </div>
        <div class="toolbar-right">
          <input ref="fileInput" type="file" accept=".xlsx" hidden @change="onFileChange" />
          <el-button v-if="canWrite" type="primary" :loading="importing" @click="triggerImport">导入订单 xlsx</el-button>
        </div>
      </div>

      <el-alert v-if="importMessage" :title="importMessage" :type="importError ? 'error' : 'success'" show-icon :closable="false" class="import-alert" />
      <el-alert v-if="errorMessage" :title="`订单列表加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

      <div class="table-scroll">
        <el-table v-loading="loading" :data="rows" size="small" border stripe height="calc(100vh - 340px)" class="order-table">
          <el-table-column label="图床" width="70" fixed="left">
            <template #default="{ row }">
              <el-image v-if="String(row.picture ?? '').trim()" :src="row.picture" :preview-src-list="[row.picture]" fit="cover" class="thumb" preview-teleported>
                <template #error><span class="thumb-error">×</span></template>
              </el-image>
              <span v-else class="muted">暂无</span>
            </template>
          </el-table-column>
          <el-table-column label="产品" width="200" fixed="left" show-overflow-tooltip>
            <template #default="{ row }">
              <a href="javascript:void(0)" class="product-link" @click="openChart(row)">{{ String(row.name ?? '').trim() || row.asin }}</a>
            </template>
          </el-table-column>
          <el-table-column prop="operation" label="运营" width="80" fixed="left" />
          <el-table-column label="ASIN" width="140" fixed="left">
            <template #default="{ row }">
              <a v-if="String(row.link ?? '').trim()" :href="row.link" target="_blank" rel="noopener noreferrer" class="link">{{ row.asin }}</a>
              <span v-else>{{ row.asin }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="country_name" label="国家" width="80" fixed="left" />
          <el-table-column
            v-for="day in dates"
            :key="day"
            :label="day.slice(5)"
            width="62"
            align="center"
          >
            <template #header>
              <el-tooltip :content="day" placement="top">
                <span class="day-head">{{ day.slice(5) }}</span>
              </el-tooltip>
            </template>
            <template #default="{ row }">
              <span class="day-cell" :class="{ empty: !row.daily_orders?.[day] }">
                <span>{{ row.daily_orders?.[day] || '' }}</span>
                <el-tooltip v-if="row.daily_operations?.[day]" placement="top" :content="operationTooltip(row.daily_operations[day])">
                  <span class="op-marker" role="img" aria-label="操作日志">★</span>
                </el-tooltip>
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="total_orders" label="合计" width="80" fixed="right" align="center" />
          <template #empty>没有找到匹配的商品</template>
        </el-table>
      </div>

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
          @current-change="loadOrderData"
        />
      </div>
    </el-card>

    <el-dialog v-model="chartVisible" :title="`订单趋势 · ${chartRow?.name || chartRow?.asin || ''}`" width="1000px" append-to-body>
      <div class="chart-toolbar">
        <div class="chart-range">
          <el-date-picker v-model="chartStart" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" />
          <span class="range-sep">至</span>
          <el-date-picker v-model="chartEnd" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" />
          <el-button type="primary" plain :loading="chartLoading" @click="loadChart(false)">查询</el-button>
          <el-button plain :loading="chartLoading" @click="loadChart(true)">最近 30 天</el-button>
        </div>
        <span class="chart-total">合计 {{ chartTotal }} 单</span>
      </div>

      <el-alert v-if="chartError" :title="chartError" type="error" show-icon :closable="false" class="dialog-error" />

      <div v-loading="chartLoading" class="chart-scroll">
        <svg v-if="chartGeometry.bars.length" :viewBox="`0 0 ${chartGeometry.width} 300`" :width="chartGeometry.width" height="300" class="bar-chart" role="img" aria-label="订单柱状图">
          <line x1="48" y1="30" x2="48" y2="260" stroke="#dcdfe6" stroke-width="1" />
          <line x1="48" y1="260" :x2="chartGeometry.width - 24" y2="260" stroke="#dcdfe6" stroke-width="1" />
          <g v-for="tick in chartGeometry.ticks" :key="tick.value">
            <line x1="48" :y1="tick.y" :x2="chartGeometry.width - 24" :y2="tick.y" stroke="#f0f2f5" stroke-width="1" />
            <text x="38" :y="tick.y + 4" text-anchor="end" fill="#909399" font-size="11">{{ tick.value }}</text>
          </g>
          <g v-for="bar in chartGeometry.bars" :key="bar.date">
            <rect :x="bar.x - bar.width / 2" :y="bar.y" :width="bar.width" :height="Math.max(bar.height, 0)" fill="#2f6fed" rx="2">
              <title>{{ bar.date }}：{{ bar.quantity }} 单</title>
            </rect>
            <text v-if="bar.label" :x="bar.x" y="278" text-anchor="middle" fill="#909399" font-size="10">{{ bar.label }}</text>
          </g>
        </svg>
        <div v-else-if="!chartLoading && !chartError" class="chart-empty">暂无订单数据</div>
      </div>

      <template #footer>
        <el-button @click="chartVisible = false">关闭</el-button>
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

.filter-select {
  width: 140px;
}

.asin-input {
  width: 180px;
}

.caption {
  font-size: 12px;
  color: #909399;
}

.scope-hint {
  font-size: 12px;
  color: #b26a00;
}

.import-alert {
  margin-bottom: 10px;
}

.table-scroll {
  width: 100%;
  overflow: auto;
}

.order-table :deep(th),
.order-table :deep(td) {
  padding: 6px 4px;
}

.day-head {
  font-size: 11px;
}

.day-cell {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
}

.day-cell.empty {
  color: #dcdfe6;
}

.op-marker {
  color: #d48806;
  font-size: 11px;
  cursor: help;
}

.thumb {
  width: 40px;
  height: 40px;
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

.muted {
  color: #c0c4cc;
}

.product-link {
  color: #303133;
  text-decoration: none;
  font-weight: 500;
}

.product-link:hover {
  color: #2f6fed;
}

.link {
  color: #2f6fed;
  text-decoration: none;
}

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

.chart-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.chart-range {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.range-sep {
  color: #909399;
  font-size: 12px;
}

.chart-total {
  font-size: 13px;
  color: #303133;
  font-weight: 600;
}

.chart-scroll {
  overflow-x: auto;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 8px;
  min-height: 220px;
}

.bar-chart {
  display: block;
}

.chart-empty {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 200px;
  color: #c0c4cc;
  font-size: 13px;
}

.dialog-error {
  margin-bottom: 10px;
}
</style>