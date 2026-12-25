<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchInventoryRows, importInventoryFiles } from '@/api/inventory'
import { clearInventoryKpiCache } from '@/utils/inventoryKpiCache'
import type { InventoryRow, InventorySummary } from '@/types/business'

interface TableColumn {
  prop: keyof InventoryRow
  label: string
  width: number
  kind?: 'text' | 'num' | 'money'
  highlight?: boolean
}

const rows = ref<InventoryRow[]>([])
const summary = ref<Partial<InventorySummary>>({})
const dateOptions = ref<string[]>([])
const siteOptions = ref<string[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const importing = ref(false)
const errorMessage = ref('')
const search = ref('')
const importDate = ref('')
const siteCode = ref('')

const fileInput = ref<HTMLInputElement | null>(null)

const columns: TableColumn[] = [
  { prop: 'importDate', label: '导入日期', width: 110 },
  { prop: 'sellerSkuSite', label: '辅助列', width: 240 },
  { prop: 'sellerSku', label: 'SellerSKU', width: 220 },
  { prop: 'sku', label: '产品SKU', width: 150 },
  { prop: 'asin', label: 'ASIN', width: 120 },
  { prop: 'siteCode', label: '站点简称', width: 90 },
  { prop: 'site', label: '站点', width: 72 },
  { prop: 'groupName', label: '小组', width: 110 },
  { prop: 'channel', label: '渠道', width: 80 },
  { prop: 'listingStatus', label: 'Listing状态', width: 100 },
  { prop: 'sales3d', label: '近3天销量', width: 92, kind: 'num' },
  { prop: 'sales7d', label: '近7天销量', width: 92, kind: 'num' },
  { prop: 'sales15d', label: '近15天销量', width: 96, kind: 'num' },
  { prop: 'sales30d', label: '近30天销量', width: 96, kind: 'num' },
  { prop: 'sales60d', label: '近60天销量', width: 96, kind: 'num' },
  { prop: 'sales90d', label: '近90天销量', width: 96, kind: 'num' },
  { prop: 'salesAmount3d', label: '近3天销售额', width: 110, kind: 'money' },
  { prop: 'salesAmount7d', label: '近7天销售额', width: 110, kind: 'money' },
  { prop: 'salesAmount15d', label: '近15天销售额', width: 116, kind: 'money' },
  { prop: 'salesAmount30d', label: '近30天销售额', width: 116, kind: 'money' },
  { prop: 'salesAmount60d', label: '近60天销售额', width: 116, kind: 'money' },
  { prop: 'salesAmount90d', label: '近90天销售额', width: 116, kind: 'money' },
  { prop: 'buyerVisits', label: '买家访问次数', width: 112, kind: 'num' },
  { prop: 'salesStatus', label: '销售状态', width: 140 },
  { prop: 'age0To90', label: '库龄0-90天', width: 100, kind: 'num' },
  { prop: 'age91To180', label: '库龄91-180天', width: 112, kind: 'num' },
  { prop: 'age181To270', label: '库龄181-270天', width: 118, kind: 'num' },
  { prop: 'age271To365', label: '库龄271-365天', width: 118, kind: 'num' },
  { prop: 'age365PlusNonUsEu', label: '365天以上(非美英欧)', width: 160, kind: 'num' },
  { prop: 'age366To455UsEu', label: '366-455天(美英欧)', width: 142, kind: 'num' },
  { prop: 'age456PlusUsEu', label: '456天以上(美英欧)', width: 142, kind: 'num' },
  { prop: 'totalInventory', label: '总库存', width: 90, kind: 'num', highlight: true },
  { prop: 'inStock', label: '在库', width: 80, kind: 'num' },
  { prop: 'available', label: '可配送', width: 86, kind: 'num' },
  { prop: 'unsellable', label: '不可售', width: 86, kind: 'num' },
  { prop: 'reserved', label: '预留', width: 80, kind: 'num' },
  { prop: 'inTransit', label: '在途', width: 80, kind: 'num' },
  { prop: 'pendingOrder', label: '建单库存', width: 96, kind: 'num' },
  { prop: 'purchaseCost', label: '采购成本', width: 100, kind: 'money' },
]

const summaryCards = computed(() => [
  { label: '记录数', value: summary.value.totalCount ?? 0 },
  { label: '链接数', value: summary.value.skuCount ?? 0 },
  { label: '总库存', value: summary.value.totalInventory ?? 0 },
  { label: '在库', value: summary.value.inStock ?? 0 },
  { label: '可配送', value: summary.value.available ?? 0 },
  { label: '不可售', value: summary.value.unsellable ?? 0 },
  { label: '预留', value: summary.value.reserved ?? 0 },
  { label: '在途', value: summary.value.inTransit ?? 0 },
  { label: '建单库存', value: summary.value.pendingOrder ?? 0 },
])

function cellText(row: InventoryRow, column: TableColumn): string {
  const value = row[column.prop]
  if (value === null || value === undefined || value === '') return '—'
  if (column.kind === 'money') {
    const num = Number(value)
    return Number.isNaN(num) ? String(value) : num.toFixed(2)
  }
  return String(value)
}

async function loadRows() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchInventoryRows({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      import_date: importDate.value,
      site_code: siteCode.value,
    })
    rows.value = result.rows
    summary.value = result.summary as unknown as Partial<InventorySummary>
    dateOptions.value = result.filters?.dates ?? []
    siteOptions.value = result.filters?.siteCodes ?? []
    if (!importDate.value && dateOptions.value.length) {
      importDate.value = dateOptions.value[0]
    }
    total.value = result.total
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  page.value = 1
  loadRows()
}

function handleReset() {
  search.value = ''
  importDate.value = dateOptions.value[0] ?? ''
  siteCode.value = ''
  handleQuery()
}

function triggerImport() {
  fileInput.value?.click()
}

async function onImportFileChange(event: Event) {
  const target = event.target as HTMLInputElement
  const files = Array.from(target.files ?? [])
  target.value = ''
  if (!files.length) return
  importing.value = true
  try {
    const result = await importInventoryFiles(files)
    ElMessage.success(result.message)
    if (result.missing_headers?.length) {
      ElMessage.warning(`文件缺少列：${result.missing_headers.join('、')}`)
    }
    // 库存已更新：清空基础概览 KPI 缓存，下次进入基础概览重新请求并缓存
    clearInventoryKpiCache()
    page.value = 1
    importDate.value = ''
    await loadRows()
  } catch (error) {
    ElMessage.error(`导入失败：${(error as Error).message}`)
  } finally {
    importing.value = false
  }
}

onMounted(loadRows)
</script>

<template>
  <div class="inventory-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <div class="page-head">
      <span class="page-hint">
        库存信息表（按 SellerSKU）：上传「导出销售作业Listing列表」CSV（可多选多个文件一起上传），按 Seller SKU + 站点简称 匹配基本信息表 seller_sku_site 过滤后入库；同一导入日重复导入会覆盖当天数据
      </span>
      <div class="page-actions">
        <input ref="fileInput" type="file" accept=".csv,.xlsx,.xls" multiple hidden @change="onImportFileChange" />
        <el-button type="primary" :loading="importing" @click="triggerImport">+ 导入库存数据</el-button>
      </div>
    </div>

    <div class="summary-strip">
      <div v-for="card in summaryCards" :key="card.label" class="summary-card">
        <span class="summary-label">{{ card.label }}</span>
        <span class="summary-value">{{ card.value }}</span>
      </div>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="search"
          placeholder="搜索 SellerSKU / SKU / ASIN / 小组 / 销售状态"
          clearable
          class="search-input"
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        />
        <el-select v-model="importDate" placeholder="导入日期" class="filter-select" @change="handleQuery">
          <el-option v-for="item in dateOptions" :key="item" :value="item" :label="item" />
        </el-select>
        <el-select v-model="siteCode" placeholder="全部站点简称" clearable class="filter-select" @change="handleQuery">
          <el-option v-for="item in siteOptions" :key="item" :value="item" :label="item" />
        </el-select>
        <el-button @click="handleQuery">查询</el-button>
        <el-button v-if="search || siteCode || importDate !== (dateOptions[0] ?? '')" link type="primary" @click="handleReset">
          重置
        </el-button>
      </div>
      <div class="toolbar-right">
        <span class="import-date">当前导入日期：{{ importDate || '—' }}</span>
      </div>
    </div>

    <el-table :data="rows" size="small" border class="inventory-table" header-cell-class-name="inventory-th">
      <el-table-column
        v-for="column in columns"
        :key="column.prop"
        :prop="column.prop"
        :label="column.label"
        :width="column.width"
        :align="column.kind ? 'right' : 'left'"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          <span v-if="cellText(row, column) === '—'" class="cell-empty">—</span>
          <span v-else :class="{ 'cell-highlight': column.highlight }">{{ cellText(row, column) }}</span>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <span class="pager-total">共 {{ total }} 条记录</span>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="prev, pager, next, sizes, jumper"
        background
        @current-change="loadRows"
        @size-change="handleQuery"
      />
    </div>

    <div v-if="!loading && !rows.length" class="empty-hint">
      暂无库存数据。点击「导入库存数据」上传重点listing报告的「导出销售作业Listing列表」CSV（支持多选多个文件）。
    </div>
  </div>
</template>

<style scoped>
.inventory-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border-radius: 8px;
  padding: 16px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.page-hint {
  font-size: 13px;
  color: #606266;
  line-height: 1.6;
  max-width: 920px;
}

.title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  margin: 0;
}

.page-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

.summary-strip {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
}

.summary-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 96px;
  padding: 10px 14px;
  background: #f5f7fa;
  border: 1px solid #ebeef5;
  border-radius: 6px;
}

.summary-label {
  font-size: 12px;
  color: #909399;
}

.summary-value {
  font-size: 18px;
  font-weight: 600;
  color: #303133;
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

.filter-select {
  width: 150px;
}

.import-date {
  font-size: 12px;
  color: #909399;
}

.inventory-table {
  width: 100%;
}

.cell-empty {
  color: #c0c4cc;
}

.cell-highlight {
  font-weight: 600;
  color: #303133;
}

.pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
}

.pager-total {
  font-size: 13px;
  color: #606266;
}

.empty-hint {
  text-align: center;
  font-size: 13px;
  color: #909399;
  padding: 16px 0;
}
</style>
