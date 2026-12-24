<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchStockMatrix, importStockExcel } from '@/api/stock'
import { useAuthStore } from '@/stores/auth'
import type { StockMatrixRow, StockWeekCell } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<StockMatrixRow[]>([])
const weekLabels = ref<string[]>([])
const weeks = ref<{ weekLabel: string; stockDate: string | null }[]>([])
const summary = ref<Record<string, number>>({})
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const totalPages = ref(1)
const loading = ref(false)
const importing = ref(false)
const errorMessage = ref('')
const search = ref('')
const metric = ref('')
const weekLimit = ref(8)

const fileInput = ref<HTMLInputElement | null>(null)

/** 顶部指标卡 */
const summaryCards = computed(() => [
  { key: 'skuCount', label: 'SKU 总数', tone: 'blue' },
  { key: 'pendingCount', label: '待建单', tone: 'amber', metric: 'pendingOrder' },
  { key: 'inTransitCount', label: '国际在途', tone: 'teal', metric: 'inTransit' },
  { key: 'adjustmentCount', label: '调整异常', tone: 'orange', metric: 'adjustmentAmount' },
  { key: 'overdueCount', label: '改派异常', tone: 'red', metric: 'overdueReassignment' },
  { key: 'stockCount', label: '备货建议', tone: 'green', metric: 'stockQuantity' },
])

/** 表格左侧固定的 SKU 信息列 */
const fixedColumns = [
  { key: 'sellerSku', label: 'SKU', width: 230, primary: true },
  { key: 'productName', label: '品名', width: 190 },
  { key: 'asin', label: 'ASIN', width: 118 },
  { key: 'account', label: '账号', width: 82, account: true },
  { key: 'site', label: '站点', width: 66 },
  { key: 'groupName', label: '小组', width: 96 },
  { key: 'salesperson', label: '销售', width: 86 },
]

/** 周单元格里展示的指标行 */
interface CellLine {
  key: string
  label: string
  alert?: boolean
  highlight?: boolean
}

const cellLines: CellLine[] = [
  { key: 'pendingOrder', label: '待建单', alert: true },
  { key: 'inTransit', label: '国际在途' },
  { key: 'availableInventory', label: 'FBA库存' },
  { key: 'adjustmentAmount', label: '调整量' },
  { key: 'overdueReassignment', label: '改派' },
  { key: 'stockQuantity', label: '备货', highlight: true },
]

function cellValue(cell: StockWeekCell | undefined, key: string): number | null {
  if (!cell) return null
  const value = (cell as unknown as Record<string, number | null>)[key]
  return typeof value === 'number' ? value : null
}

/** 格子是否有内容：全空则不显示占位符 */
function cellEmpty(cell: StockWeekCell | undefined): boolean {
  if (!cell) return true
  return cellLines.every((line) => {
    const v = cellValue(cell, line.key)
    return v === null || v === 0
  })
}

/** 该格子是否含异常（用于底色提示） */
function cellHasAlert(cell: StockWeekCell | undefined): boolean {
  if (!cell) return false
  const pending = cellValue(cell, 'pendingOrder')
  const overdue = cellValue(cell, 'overdueReassignment')
  return (pending ?? 0) > 0 || (overdue ?? 0) > 0
}

function weekDate(label: string): string {
  const found = weeks.value.find((w) => w.weekLabel === label)
  return found?.stockDate ?? ''
}

async function loadMatrix() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchStockMatrix({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      metric: metric.value,
      weeks: weekLimit.value,
    })
    rows.value = result.rows
    weekLabels.value = result.week_labels
    weeks.value = result.weeks
    summary.value = result.summary as unknown as Record<string, number>
    total.value = result.total
    totalPages.value = result.total_pages
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function setMetric(next: string) {
  metric.value = metric.value === next ? '' : next
  page.value = 1
  loadMatrix()
}

let searchTimer: number | undefined
function scheduleSearch() {
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    page.value = 1
    loadMatrix()
  }, 300)
}

function changePageSize() {
  page.value = 1
  loadMatrix()
}

function clearFilters() {
  search.value = ''
  metric.value = ''
  page.value = 1
  loadMatrix()
}

function triggerImport() {
  fileInput.value?.click()
}

async function onImportFileChange(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  target.value = ''
  if (!file) return
  importing.value = true
  try {
    const result = await importStockExcel(file)
    const stats = result.stats
    ElMessage.success(
      `${result.message}；跳过空 SKU ${stats.skipped_missing_sku ?? 0} 条，未匹配产品 ${stats.unmatched_products ?? 0} 条`,
    )
    if (result.missing_headers?.length) {
      ElMessage.warning(`文件缺少列：${result.missing_headers.join('、')}`)
    }
    page.value = 1
    await loadMatrix()
  } catch (error) {
    ElMessage.error(`导入失败：${(error as Error).message}`)
  } finally {
    importing.value = false
  }
}

onMounted(loadMatrix)
</script>

<template>
  <div class="stock-board" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <!-- 顶部指标 -->
    <div class="summary-row">
      <button
        v-for="card in summaryCards"
        :key="card.key"
        type="button"
        class="summary-card"
        :class="[`tone-${card.tone}`, { active: card.metric && metric === card.metric, clickable: !!card.metric }]"
        @click="card.metric && setMetric(card.metric)"
      >
        <span class="summary-label">{{ card.label }}</span>
        <strong class="summary-value">{{ summary[card.key] ?? 0 }}</strong>
      </button>
    </div>

    <!-- 工具栏 -->
    <div class="toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="search"
          placeholder="搜索 SKU / ASIN / 品名 / FNSKU"
          clearable
          class="search-input"
          @input="scheduleSearch"
        />
        <el-select v-model="weekLimit" class="week-select" @change="loadMatrix">
          <el-option :value="4" label="最近 4 周" />
          <el-option :value="8" label="最近 8 周" />
          <el-option :value="12" label="最近 12 周" />
        </el-select>
        <el-button v-if="search || metric" plain @click="clearFilters">清除筛选</el-button>
      </div>
      <div class="toolbar-right">
        <input ref="fileInput" type="file" accept=".xlsx,.xls" hidden @change="onImportFileChange" />
        <el-button v-if="canWrite" type="primary" :loading="importing" @click="triggerImport">
          导入备货需求
        </el-button>
      </div>
    </div>

    <!-- 矩阵表 -->
    <el-table :data="rows" size="small" border class="matrix-table" height="calc(100vh - 340px)">
      <el-table-column
        v-for="column in fixedColumns"
        :key="column.key"
        :label="column.label"
        :width="column.width"
        fixed="left"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          <div v-if="column.primary" class="cell-primary">
            <span class="sku">{{ row.sellerSku }}</span>
            <span v-if="row.productName" class="product-name">{{ row.productName }}</span>
          </div>
          <span v-else-if="column.account" class="account-chip" :title="row.accountName || row.account">
            {{ row.account || '—' }}
          </span>
          <span v-else>{{ row[column.key] || '—' }}</span>
        </template>
      </el-table-column>

      <el-table-column
        v-for="week in weekLabels"
        :key="week"
        :label="week"
        width="150"
        align="left"
      >
        <template #header>
          <div class="week-header">
            <span class="week-label">{{ week }}</span>
            <span class="week-date">{{ weekDate(week) }}</span>
          </div>
        </template>
        <template #default="{ row }">
          <div
            v-if="!cellEmpty(row.weekly?.[week])"
            class="cell-metrics"
            :class="{ alert: cellHasAlert(row.weekly?.[week]) }"
          >
            <div v-for="line in cellLines" :key="line.key" class="metric-line">
              <span class="metric-label">{{ line.label }}</span>
              <span
                class="metric-value"
                :class="{
                  zero: !cellValue(row.weekly?.[week], line.key),
                  warn: line.alert && (cellValue(row.weekly?.[week], line.key) ?? 0) > 0,
                  strong: line.highlight && (cellValue(row.weekly?.[week], line.key) ?? 0) > 0,
                }"
              >
                {{ cellValue(row.weekly?.[week], line.key) ?? 0 }}
              </span>
            </div>
          </div>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>
    </el-table>

    <!-- 分页 -->
    <div class="pager">
      <span class="pager-total">共 {{ total }} 个 SKU</span>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="prev, pager, next, sizes, jumper"
        background
        @current-change="loadMatrix"
        @size-change="changePageSize"
      />
    </div>

    <p v-if="!loading && !rows.length" class="empty-hint">
      暂无备货数据。请点击「导入备货需求」上传「成都第二梯队备货需求_YYMMDD.xlsx」，系统会按文件名自动识别周次。
    </p>
    <p v-if="totalPages > 1" class="pager-hint">第 {{ page }} / {{ totalPages }} 页</p>
  </div>
</template>

<style scoped>
.stock-board {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 14px 16px 16px;
}

.summary-row {
  display: flex;
  align-items: stretch;
  gap: 12px;
  flex-wrap: wrap;
}

.summary-card {
  --tone: #2f6fed;
  --tone-soft: rgba(47, 111, 237, 0.08);
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  min-width: 148px;
  padding: 14px 20px;
  border: 1px solid var(--tone-soft);
  border-radius: 8px;
  background: #fff;
  text-align: left;
  font-family: inherit;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.summary-card.clickable {
  cursor: pointer;
}

.summary-card.clickable:hover {
  background: var(--tone-soft);
}

.summary-card.active {
  background: var(--tone-soft);
  border-color: var(--tone);
}

.summary-label {
  font-size: 13px;
  color: #606266;
}

.summary-value {
  font-size: 28px;
  font-weight: 600;
  line-height: 1.1;
  color: var(--tone);
  font-variant-numeric: tabular-nums;
}

.summary-card.active .summary-label {
  color: var(--tone);
}

.tone-blue { --tone: #2f6fed; --tone-soft: rgba(47, 111, 237, 0.08); }
.tone-amber { --tone: #d98324; --tone-soft: rgba(217, 131, 36, 0.09); }
.tone-teal { --tone: #2f9e6e; --tone-soft: rgba(47, 158, 110, 0.09); }
.tone-orange { --tone: #e06c3a; --tone-soft: rgba(224, 108, 58, 0.09); }
.tone-red { --tone: #d03050; --tone-soft: rgba(208, 48, 80, 0.09); }
.tone-green { --tone: #12a150; --tone-soft: rgba(18, 161, 80, 0.09); }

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

.week-select {
  width: 130px;
}

.matrix-table :deep(.cell) {
  padding: 4px 6px;
  font-size: 12px;
}

.cell-primary {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 1.4;
}

.sku {
  font-size: 12px;
  font-weight: 500;
  color: #1f2733;
  word-break: break-all;
}

.product-name {
  font-size: 11px;
  color: #909399;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

/* 账号是看板的数据区分维度（同一 SKU 不同账号各自一行），做成标签便于辨识 */
.account-chip {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 3px;
  background: #eef2fd;
  color: #2f6fed;
  font-size: 11px;
  font-weight: 500;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  white-space: nowrap;
}

.week-header {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.3;
}

.week-label {
  font-size: 12px;
  font-weight: 600;
  color: #303133;
}

.week-date {
  font-size: 10px;
  color: #b0b5bd;
  font-weight: 400;
}

.cell-metrics {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.cell-metrics.alert {
  background: #fff8f0;
  border-radius: 4px;
  padding: 3px 4px;
  margin: -3px -4px;
}

.metric-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
  line-height: 1.45;
}

.metric-label {
  font-size: 11px;
  color: #909399;
  white-space: nowrap;
}

.metric-value {
  font-size: 12px;
  color: #303133;
  font-variant-numeric: tabular-nums;
}

.metric-value.zero {
  color: #c8ccd4;
}

.metric-value.warn {
  color: #d98324;
  font-weight: 600;
}

.metric-value.strong {
  color: #12a150;
  font-weight: 600;
}

.cell-empty {
  color: #dcdfe6;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.pager-total {
  font-size: 12px;
  color: #909399;
}

.empty-hint {
  margin: 0;
  padding: 24px;
  text-align: center;
  font-size: 13px;
  color: #909399;
  background: #fafcff;
  border-radius: 6px;
}

.pager-hint {
  margin: 0;
  font-size: 12px;
  color: #b0b5bd;
  text-align: right;
}
</style>
