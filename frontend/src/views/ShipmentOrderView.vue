<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { fetchShipmentOrders, importShipmentExcel } from '@/api/shipment'
import { useAuthStore } from '@/stores/auth'
import type { ShipmentOrderRow } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<ShipmentOrderRow[]>([])
const summary = ref<Record<string, number>>({})
const statusOptions = ref<string[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const totalPages = ref(1)
const loading = ref(false)
const importing = ref(false)
const errorMessage = ref('')
const search = ref('')
const status = ref('')
const batchCount = ref(0)

const fileInput = ref<HTMLInputElement | null>(null)

/** 已到货类的状态（用于简化为「已到货」标签） */
const ARRIVED_STATUSES = ['平台仓全部上架', '发运完成', '部分到货，不等待剩余', '平台已签收，待上架']

function statusLabel(value: string | null): string {
  if (!value) return '在途'
  if (value === '已作废') return '已作废'
  if (ARRIVED_STATUSES.includes(value)) return '已到货'
  return '在途'
}

function statusTagType(value: string | null): 'success' | 'info' | 'danger' | 'warning' {
  const label = statusLabel(value)
  if (label === '已到货') return 'info'
  if (label === '已作废') return 'danger'
  return 'success'
}

async function loadShipments() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchShipmentOrders({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      status: status.value,
    })
    rows.value = result.rows
    summary.value = result.summary as unknown as Record<string, number>
    statusOptions.value = result.filters?.statuses ?? []
    total.value = result.total
    totalPages.value = result.total_pages
    batchCount.value = result.summary?.shipmentCount ?? 0
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function handleQuery() {
  page.value = 1
  loadShipments()
}

function handleStatusChange() {
  page.value = 1
  loadShipments()
}

function handleReset() {
  search.value = ''
  status.value = ''
  handleQuery()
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
    const result = await importShipmentExcel(file)
    ElMessage.success(result.message)
    if (result.missing_headers?.length) {
      ElMessage.warning(`文件缺少列：${result.missing_headers.join('、')}`)
    }
    page.value = 1
    await loadShipments()
  } catch (error) {
    ElMessage.error(`导入失败：${(error as Error).message}`)
  } finally {
    importing.value = false
  }
}

function handleMarkArrival(row: ShipmentOrderRow) {
  ElMessage.info(`「标记到货」功能待接入：${row.shipmentNo ?? row.sellerSku ?? ''}`)
}

function handleDelete(row: ShipmentOrderRow) {
  ElMessage.info(`「删除」功能待接入：${row.shipmentNo ?? row.sellerSku ?? ''}`)
}

onMounted(loadShipments)
</script>

<template>
  <div class="shipment-page" v-loading="loading">
    <el-alert v-if="errorMessage" :title="`加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

    <div class="page-head">
      <span class="page-hint">
        发运单：sku 维度导出文件（CSV / Excel）导入，按 seller_sku + 账号简称 匹配基本信息表过滤后入库，覆盖全部运营
      </span>
      <div class="page-actions">
        <input ref="fileInput" type="file" accept=".csv,.xlsx,.xls" hidden @change="onImportFileChange" />
        <el-button v-if="canWrite" type="primary" :loading="importing" @click="triggerImport">
          + 导入发运单
        </el-button>
      </div>
    </div>

    <div class="toolbar">
      <div class="toolbar-left">
        <el-input
          v-model="search"
          placeholder="搜索产品名 / SellerSKU / 发运单号"
          clearable
          class="search-input"
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        />
        <el-select v-model="status" placeholder="全部状态" clearable class="filter-select" @change="handleStatusChange">
          <el-option v-for="item in statusOptions" :key="item" :value="item" :label="item" />
        </el-select>
        <el-button @click="handleQuery">查询</el-button>
        <el-button v-if="search || status" link type="primary" @click="handleReset">重置</el-button>
      </div>
      <div class="toolbar-right">
        <span class="batch-count">共 {{ batchCount }} 个批次</span>
      </div>
    </div>

    <el-table :data="rows" size="small" class="shipment-table" header-cell-class-name="shipment-th">
      <el-table-column prop="productName" label="产品名称" min-width="200" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.productName">{{ row.productName }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="sellerSku" label="SellerSKU" min-width="210" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.sellerSku">{{ row.sellerSku }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="shipmentNo" label="发运单号" min-width="170" show-overflow-tooltip />

      <el-table-column prop="shipmentDate" label="发运日" width="110">
        <template #default="{ row }">
          <span v-if="row.shipmentDate">{{ row.shipmentDate }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="logisticsType" label="运输方式" width="110">
        <template #default="{ row }">
          <el-select :model-value="row.logisticsType || ''" size="small" disabled class="transport-select">
            <el-option :value="row.logisticsType || ''" :label="row.logisticsType || '—'" />
          </el-select>
        </template>
      </el-table-column>

      <el-table-column prop="inTransitDays" label="在途天数" width="90" align="center">
        <template #default="{ row }">
          <span v-if="row.inTransitDays !== null && row.inTransitDays !== ''">{{ row.inTransitDays }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="arrivalDate" label="到货日" width="130">
        <template #default="{ row }">
          <span v-if="row.arrivalDate" class="arrival-link">✎ {{ row.arrivalDate }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="quantity" label="数量" width="80" align="center">
        <template #default="{ row }">
          <span v-if="row.quantity !== null && row.quantity !== ''">{{ row.quantity }}</span>
          <span v-else class="cell-empty">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="shipmentStatus" label="状态" width="92" align="center">
        <template #default="{ row }">
          <el-tooltip :content="row.shipmentStatus || '—'" placement="top" :show-after="300">
            <el-tag size="small" :type="statusTagType(row.shipmentStatus)" effect="light">
              {{ statusLabel(row.shipmentStatus) }}
            </el-tag>
          </el-tooltip>
        </template>
      </el-table-column>

      <el-table-column label="来源" width="90" align="center">
        <template #default>
          <el-tag size="small" type="primary" effect="plain">发运单</el-tag>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="110" align="center" fixed="right">
        <template #default="{ row }">
          <div class="op-links">
            <el-button link type="primary" size="small" @click="handleMarkArrival(row)">标记到货</el-button>
            <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
          </div>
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
        @current-change="loadShipments"
        @size-change="handleQuery"
      />
    </div>

    <div v-if="!loading && !rows.length" class="empty-hint">
      暂无发运单数据。点击「导入发运单」上传 sku 维度文件（CSV / Excel），需包含「seller_sku」「账号简称」列。
    </div>
  </div>
</template>

<style scoped>
.shipment-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 14px 18px 18px;
}

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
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
  width: 260px;
}

.filter-select {
  width: 170px;
}

.batch-count {
  font-size: 12px;
  color: #606266;
}

.shipment-table :deep(.cell) {
  font-size: 13px;
}

.shipment-table :deep(.shipment-th) {
  background: #f7f8fa;
  color: #303133;
  font-weight: 600;
}

.transport-select {
  width: 92px;
}

.transport-select :deep(.el-select__wrapper) {
  min-height: 26px;
  padding: 0 8px;
  box-shadow: none;
  background: #f7f8fa;
}

.arrival-link {
  color: #2f6fed;
  font-size: 13px;
}

.cell-empty {
  color: #c8ccd4;
}

.op-links {
  display: flex;
  flex-direction: column;
  align-items: center;
  line-height: 1.4;
}

.op-links .el-button + .el-button {
  margin-left: 0;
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
  padding: 32px;
  text-align: center;
  font-size: 13px;
  color: #909399;
  background: #fafcff;
  border-radius: 6px;
}
</style>
