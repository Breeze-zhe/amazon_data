<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchOperations } from '@/api/basic'
import { fetchInventoryKpiByOperation, fetchInventoryKpiByRegion } from '@/api/inventory'
import type { InventoryKpi, InventoryKpiRow } from '@/types/business'
import {
  clearInventoryKpiCache,
  getInventoryKpiCache,
  inventoryKpiCacheKey,
  setInventoryKpiCache,
} from '@/utils/inventoryKpiCache'

type KpiKind = 'by-operation' | 'by-region'

interface KpiTableRow extends InventoryKpiRow {
  isTotal?: boolean
}

const loading = ref(false)
const errorMessage = ref('')
const operationOptions = ref<string[]>([])

// ----------------------------- 运营维度核心库存KPI -----------------------------
const operationFilter = ref('')
const operationKpi = ref<InventoryKpi | null>(null)
const operationLoading = ref(false)
const operationError = ref('')

// ----------------------------- 区域维度核心库存KPI -----------------------------
const regionFilter = ref('')
const regionKpi = ref<InventoryKpi | null>(null)
const regionLoading = ref(false)
const regionError = ref('')

const operationRows = computed<KpiTableRow[]>(() => withTotal(operationKpi.value))
const regionRows = computed<KpiTableRow[]>(() => withTotal(regionKpi.value))

function withTotal(kpi: InventoryKpi | null): KpiTableRow[] {
  if (!kpi) return []
  const rows: KpiTableRow[] = [...(kpi.rows ?? [])]
  if (kpi.total) rows.push({ ...kpi.total, isTotal: true })
  return rows
}

function rowClassName({ row }: { row: KpiTableRow }) {
  return row.isTotal ? 'total-row' : ''
}

/** 空结果也补一行总计（全 0），避免页面空白 */
const hasOperationData = computed(() => (operationKpi.value?.rows?.length ?? 0) > 0)
const hasRegionData = computed(() => (regionKpi.value?.rows?.length ?? 0) > 0)

function formatInt(value: unknown) {
  const num = Number(value ?? 0)
  if (!Number.isFinite(num)) return '0'
  return Math.round(num).toLocaleString('en-US')
}

function formatAmount(value: unknown) {
  const num = Number(value ?? 0)
  if (!Number.isFinite(num)) return '0.00'
  return num.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function formatRatio(value: unknown) {
  const num = Number(value ?? 0)
  if (!Number.isFinite(num)) return '0.00%'
  return `${num.toFixed(2)}%`
}

/** 异步加载 KPI：优先命中客户端缓存，未命中再请求后端（后端同样按权限+筛选缓存） */
async function loadKpi(kind: KpiKind, operation: string, force = false) {
  const key = inventoryKpiCacheKey(kind, operation)
  const target = kind === 'by-operation' ? operationKpi : regionKpi
  const loadingRef = kind === 'by-operation' ? operationLoading : regionLoading
  const errorRef = kind === 'by-operation' ? operationError : regionError

  if (!force) {
    const cached = getInventoryKpiCache<InventoryKpi>(key)
    if (cached) {
      target.value = cached
      errorRef.value = ''
      return
    }
  }
  loadingRef.value = true
  errorRef.value = ''
  try {
    const result = kind === 'by-operation'
      ? await fetchInventoryKpiByOperation(operation)
      : await fetchInventoryKpiByRegion(operation)
    setInventoryKpiCache(key, result)
    // 请求期间可能已切换筛选条件，仅当仍为当前筛选时更新展示
    const current = kind === 'by-operation' ? operationFilter.value : regionFilter.value
    if (current === operation) {
      target.value = result
    }
  } catch (error) {
    errorRef.value = (error as Error).message
  } finally {
    loadingRef.value = false
  }
}

function changeOperationFilter() {
  void loadKpi('by-operation', operationFilter.value || '')
}

function changeRegionFilter() {
  void loadKpi('by-region', regionFilter.value || '')
}

async function refreshSection(kind: KpiKind) {
  clearInventoryKpiCache()
  const operation = kind === 'by-operation' ? operationFilter.value || '' : regionFilter.value || ''
  await loadKpi(kind, operation, true)
}

function refreshAll() {
  loading.value = true
  errorMessage.value = ''
  void Promise.all([
    loadKpi('by-operation', operationFilter.value || ''),
    loadKpi('by-region', regionFilter.value || ''),
  ]).finally(() => {
    loading.value = false
  })
}

onMounted(() => {
  // 两张表异步加载，互不阻塞；命中缓存直接展示
  void loadKpi('by-operation', '')
  void loadKpi('by-region', '')
  fetchOperations()
    .then((res) => {
      operationOptions.value = res?.operations ?? []
    })
    .catch(() => undefined)
})
</script>

<template>
  <div class="kpi-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <div class="page-head">
      <span class="page-hint">
        库存基础概览 · 冗余情况：基于最近一次导入的库存快照（amz_inventory_data），先按行汇总「库龄90以上数量 / 冗余数量」，再乘采购成本得到金额与占比。
      </span>
      <el-button size="small" type="primary" plain @click="refreshAll">刷新</el-button>
    </div>

    <section class="section">
      <div class="section-heading">
        <h2>运营维度核心库存KPI</h2>
        <span v-if="operationKpi?.import_date" class="section-meta">统计日期：{{ operationKpi.import_date }}</span>
      </div>
      <div class="toolbar">
        <el-select
          v-model="operationFilter"
          size="small"
          class="filter-select"
          placeholder="运营人员"
          clearable
          @change="changeOperationFilter"
        >
          <el-option v-for="name in operationOptions" :key="name" :label="name" :value="name" />
        </el-select>
        <span class="toolbar-meta">
          {{ hasOperationData ? `共 ${operationKpi?.rows?.length ?? 0} 个运营` : '暂无库存数据' }}
        </span>
        <el-button class="toolbar-refresh" size="small" :loading="operationLoading" @click="refreshSection('by-operation')">
          刷新
        </el-button>
      </div>

      <el-alert
        v-if="operationError"
        :title="`运营维度核心库存KPI加载失败：${operationError}`"
        type="error"
        show-icon
        :closable="false"
      />

      <el-table
        v-loading="operationLoading"
        :data="operationRows"
        size="small"
        border
        class="kpi-table"
        :row-class-name="rowClassName"
        empty-text="暂无库存数据，请先在「库存列表」导入库存文件"
      >
        <el-table-column prop="name" label="运营人员" min-width="120" fixed="left" />
        <el-table-column prop="qty90" label="库龄90以上数量" min-width="120" align="right">
          <template #default="{ row }">{{ formatInt(row.qty90) }}</template>
        </el-table-column>
        <el-table-column prop="amount90" label="库龄90+库存金额" min-width="130" align="right">
          <template #default="{ row }">{{ formatAmount(row.amount90) }}</template>
        </el-table-column>
        <el-table-column prop="ratio90" label="库龄90+金额占比" min-width="130" align="right">
          <template #default="{ row }">{{ formatRatio(row.ratio90) }}</template>
        </el-table-column>
        <el-table-column prop="redundant_qty" label="冗余库存数量" min-width="116" align="right">
          <template #default="{ row }">{{ formatInt(row.redundant_qty) }}</template>
        </el-table-column>
        <el-table-column prop="redundant_amount" label="冗余库存金额" min-width="126" align="right">
          <template #default="{ row }">{{ formatAmount(row.redundant_amount) }}</template>
        </el-table-column>
        <el-table-column prop="redundant_ratio" label="冗余金额占比" min-width="116" align="right">
          <template #default="{ row }">{{ formatRatio(row.redundant_ratio) }}</template>
        </el-table-column>
        <el-table-column prop="in_stock_amount" label="在库库存金额" min-width="130" align="right">
          <template #default="{ row }">{{ formatAmount(row.in_stock_amount) }}</template>
        </el-table-column>
      </el-table>
    </section>

    <section class="section">
      <div class="section-heading">
        <h2>区域维度核心库存KPI</h2>
        <span v-if="regionKpi?.import_date" class="section-meta">统计日期：{{ regionKpi.import_date }}</span>
      </div>
      <div class="toolbar">
        <el-select
          v-model="regionFilter"
          size="small"
          class="filter-select"
          placeholder="运营人员"
          clearable
          @change="changeRegionFilter"
        >
          <el-option v-for="name in operationOptions" :key="name" :label="name" :value="name" />
        </el-select>
        <span class="toolbar-meta">
          {{ hasRegionData ? `共 ${regionKpi?.rows?.length ?? 0} 个区域` : '暂无库存数据' }}
        </span>
        <el-button class="toolbar-refresh" size="small" :loading="regionLoading" @click="refreshSection('by-region')">
          刷新
        </el-button>
      </div>

      <el-alert
        v-if="regionError"
        :title="`区域维度核心库存KPI加载失败：${regionError}`"
        type="error"
        show-icon
        :closable="false"
      />

      <el-table
        v-loading="regionLoading"
        :data="regionRows"
        size="small"
        border
        class="kpi-table"
        :row-class-name="rowClassName"
        empty-text="暂无库存数据，请先在「库存列表」导入库存文件"
      >
        <el-table-column prop="name" label="区域" min-width="112" fixed="left" />
        <el-table-column prop="qty90" label="库龄90以上数量" min-width="120" align="right">
          <template #default="{ row }">{{ formatInt(row.qty90) }}</template>
        </el-table-column>
        <el-table-column prop="amount90" label="库龄90+库存金额" min-width="130" align="right">
          <template #default="{ row }">{{ formatAmount(row.amount90) }}</template>
        </el-table-column>
        <el-table-column prop="ratio90" label="库龄90+金额占比" min-width="130" align="right">
          <template #default="{ row }">{{ formatRatio(row.ratio90) }}</template>
        </el-table-column>
        <el-table-column prop="redundant_qty" label="冗余库存数量" min-width="116" align="right">
          <template #default="{ row }">{{ formatInt(row.redundant_qty) }}</template>
        </el-table-column>
        <el-table-column prop="redundant_amount" label="冗余库存金额" min-width="126" align="right">
          <template #default="{ row }">{{ formatAmount(row.redundant_amount) }}</template>
        </el-table-column>
        <el-table-column prop="redundant_ratio" label="冗余金额占比" min-width="116" align="right">
          <template #default="{ row }">{{ formatRatio(row.redundant_ratio) }}</template>
        </el-table-column>
        <el-table-column prop="in_stock_amount" label="在库库存金额" min-width="130" align="right">
          <template #default="{ row }">{{ formatAmount(row.in_stock_amount) }}</template>
        </el-table-column>
      </el-table>
    </section>

    <div class="footnote">
      口径：库龄90以上数量 = 91-180 + 181-270 + 271-365 + 365天以上(非美英欧) + 366-455天(美英欧) + 456天以上(美英欧)；
      冗余库存数量 = 181-270 + 271-365 + 365天以上(非美英欧) + 366-455天(美英欧) + 456天以上(美英欧)；
      金额 = 数量 × 采购成本；占比 = 金额 ÷ 在库库存金额（在库库存金额 = 在库 × 采购成本）。
    </div>
  </div>
</template>

<style scoped>
.kpi-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.page-hint {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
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

.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}

.filter-select {
  width: 156px;
}

.toolbar-meta {
  font-size: 12px;
  color: #909399;
}

.toolbar-refresh {
  margin-left: auto;
}

.kpi-table :deep(.total-row) {
  font-weight: 600;
  background: #f7f9fc;
}

.kpi-table :deep(.total-row td.el-table__cell) {
  background: #f7f9fc;
}

.footnote {
  font-size: 12px;
  color: #a8abb2;
  line-height: 1.7;
}
</style>
