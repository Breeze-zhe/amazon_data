<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchStockData, fetchStockHistory, importStockExcel } from '@/api/stock'
import { useAuthStore } from '@/stores/auth'
import type { Row } from '@/types/business'

const route = useRoute()
const auth = useAuthStore()
const canWrite = auth.can('business:write')

const columns = [
  { key: 'stock_id', label: 'ID', width: 70 },
  { key: 'name', label: '产品', width: 180 },
  { key: 'asin', label: 'ASIN', width: 120 },
  { key: 'link', label: '链接', width: 80 },
  { key: 'stock_date', label: '日期', width: 106 },
  { key: 'available_inventory', label: 'FBA可用库存', width: 116 },
  { key: 'in_transit', label: '国际在途', width: 100 },
  { key: 'pending_order', label: '厚街待建单数量', width: 136 },
  { key: 'adjustment_amount', label: '调整量待备货数量', width: 148 },
  { key: 'overdue_reassignment', label: '货件超期关闭等待改派数量', width: 190 },
  { key: 'stocking_method', label: '销售建议头程方式', width: 150 },
  { key: 'sea_quantity', label: '销售建议空运数量', width: 150 },
  { key: 'air_quantity', label: '销售建议其他运输方式数量', width: 190 },
]

const historyColumns = [
  { key: 'stock_date', label: '日期' },
  { key: 'available_inventory', label: 'FBA可用库存' },
  { key: 'in_transit', label: '国际在途' },
  { key: 'pending_order', label: '厚街待建单数量' },
  { key: 'adjustment_amount', label: '调整量待备货数量' },
  { key: 'overdue_reassignment', label: '货件超期关闭等待改派数量' },
  { key: 'stocking_method', label: '销售建议头程方式' },
  { key: 'sea_quantity', label: '销售建议空运数量' },
  { key: 'air_quantity', label: '销售建议其他运输方式数量' },
]

const metricCards = [
  { key: 'pending_order', label: '厚存建单数', hint: '厚街待建单数量 > 0' },
  { key: 'adjustment_amount', label: '调整数', hint: '调整量待备货数量 > 0' },
  { key: 'overdue_reassignment', label: '超期改派数', hint: '货件超期关闭等待改派数量 > 0' },
  { key: 'stocking_method', label: '备货数', hint: '销售建议头程方式不为空' },
]

const rows = ref<Row[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')
const search = ref('')
const metric = ref('')
const stockDate = ref('')
const summary = reactive<Record<string, number>>({
  pending_order: 0,
  adjustment_amount: 0,
  overdue_reassignment: 0,
  stocking_method: 0,
})

const importing = ref(false)
const fileInput = ref<HTMLInputElement | null>(null)

const detailVisible = ref(false)
const detailRow = ref<Row | null>(null)
const historyRows = ref<Row[]>([])
const historyLoading = ref(false)
const historyError = ref('')

let searchTimer: number | undefined

async function loadStockData() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchStockData({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      metric: metric.value,
    })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
    stockDate.value = result.date || ''
    metric.value = result.metric || ''
    Object.assign(summary, { pending_order: 0, adjustment_amount: 0, overdue_reassignment: 0, stocking_method: 0 }, result.summary ?? {})
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function scheduleSearch() {
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    page.value = 1
    loadStockData()
  }, 280)
}

function setMetric(next: string) {
  metric.value = metric.value === next ? '' : next
  page.value = 1
  loadStockData()
}

function clearSearch() {
  search.value = ''
  page.value = 1
  loadStockData()
}

function changePageSize() {
  page.value = 1
  loadStockData()
}

function triggerImport() {
  if (importing.value) return
  fileInput.value?.click()
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || importing.value) return
  importing.value = true
  try {
    const result = await importStockExcel(file)
    const stats = result.stats ?? {}
    ElMessage.success(
      `导入完成：新增 ${stats.inserted_rows ?? 0} 条，未匹配 ${stats.skipped_unmatched_sku ?? 0} 条`,
    )
    page.value = 1
    await loadStockData()
  } catch (error) {
    ElMessage.error(`库存数据导入失败：${(error as Error).message}`)
  } finally {
    importing.value = false
    input.value = ''
  }
}

async function openDetail(row: Row) {
  detailRow.value = row
  detailVisible.value = true
  historyRows.value = []
  historyError.value = ''
  const sellerSku = String(row.seller_sku ?? '').trim()
  if (!sellerSku) {
    historyError.value = '缺少 Seller SKU，无法查询库存历史'
    return
  }
  historyLoading.value = true
  try {
    const result = await fetchStockHistory(sellerSku)
    historyRows.value = result.rows ?? []
  } catch (error) {
    historyError.value = (error as Error).message
  } finally {
    historyLoading.value = false
  }
}

onMounted(async () => {
  const queryMetric = String(route.query.metric ?? '')
  if (['pending_order', 'adjustment_amount', 'overdue_reassignment', 'stocking_method'].includes(queryMetric)) {
    metric.value = queryMetric
  }
  await loadStockData()
})
</script>

<template>
  <div class="stock-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-input v-model="search" placeholder="搜索产品 / ASIN / SKU / 国家 / 小组 / 备货方式…" clearable class="search-input" @input="scheduleSearch" @clear="clearSearch" />
          <span v-if="stockDate" class="caption">最新备货日期：{{ stockDate }}</span>
          <span v-if="auth.dataScopeRestricted" class="scope-hint">数据范围：仅本人（{{ auth.dataScopeOperation }}）</span>
        </div>
        <div class="toolbar-right">
          <input ref="fileInput" type="file" accept=".xlsx,.xls" hidden @change="onFileChange" />
          <el-button v-if="canWrite" type="primary" :loading="importing" @click="triggerImport">导入库存 Excel</el-button>
        </div>
      </div>

      <div class="metric-row">
        <button
          v-for="card in metricCards"
          :key="card.key"
          type="button"
          class="metric-chip"
          :class="{ active: metric === card.key }"
          :title="card.hint"
          @click="setMetric(card.key)"
        >
          <span>{{ card.label }}</span>
          <strong>{{ summary[card.key] ?? 0 }}</strong>
        </button>
      </div>

      <el-alert v-if="errorMessage" :title="`库存数据加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe height="calc(100vh - 330px)" class="data-table">
        <el-table-column
          v-for="column in columns"
          :key="column.key"
          :label="column.label"
          :width="column.width"
          :min-width="column.width"
          show-overflow-tooltip
        >
          <template #default="{ row }">
            <a v-if="column.key === 'link' && String(row.link ?? '').trim()" :href="row.link" target="_blank" rel="noopener noreferrer" class="link">打开</a>
            <span v-else-if="column.key === 'link'" class="muted">暂无</span>
            <span v-else>{{ String(row[column.key] ?? '').trim() || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">库存历史</el-button>
          </template>
        </el-table-column>
        <template #empty>暂无库存数据</template>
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
          @current-change="loadStockData"
        />
      </div>
    </el-card>

    <el-dialog v-model="detailVisible" title="库存历史" width="1000px" append-to-body>
      <div v-if="detailRow" class="detail-head">
        <span class="detail-name">{{ detailRow.name || detailRow.asin || '—' }}</span>
        <span class="detail-meta">Seller SKU：{{ detailRow.seller_sku || '—' }}</span>
        <span class="detail-meta">ASIN：{{ detailRow.asin || '—' }}</span>
        <span class="detail-meta">国家：{{ detailRow.country_name || '—' }}</span>
      </div>
      <el-alert v-if="historyError" :title="`库存历史加载失败：${historyError}`" type="error" show-icon :closable="false" class="dialog-error" />
      <el-table v-loading="historyLoading" :data="historyRows" size="small" border max-height="420">
        <el-table-column v-for="column in historyColumns" :key="column.key" :prop="column.key" :label="column.label" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row[column.key] ?? '').trim() || '-' }}</template>
        </el-table-column>
        <template #empty>暂无库存历史</template>
      </el-table>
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
  gap: 10px;
  flex-wrap: wrap;
}

.search-input {
  width: 320px;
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
}

.metric-chip strong {
  color: #12a150;
  font-size: 13px;
}

.metric-chip.active {
  border-color: #12a150;
  background: #eefaf3;
  color: #12a150;
}

.link {
  color: #2f6fed;
  text-decoration: none;
}

.muted {
  color: #c0c4cc;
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

.detail-head {
  display: flex;
  align-items: baseline;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.detail-name {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.detail-meta {
  font-size: 12px;
  color: #909399;
}

.dialog-error {
  margin-bottom: 10px;
}
</style>