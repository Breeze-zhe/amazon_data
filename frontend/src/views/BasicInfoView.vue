<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  fetchBasicInfo,
  fetchOperations,
  fetchStatusTags,
  refreshBasicInfo,
  updateBasicInfo,
} from '@/api/basic'
import { useAuthStore } from '@/stores/auth'
import type { Row, StatusTagGroups } from '@/types/business'

interface Column {
  key: string
  label: string
  width?: number
}

interface EditField {
  key: string
  label: string
  type: 'text' | 'textarea' | 'date' | 'select' | 'tag-select'
  maxlength?: number
}

const columns: Column[] = [
  { key: 'id', label: 'ID', width: 70 },
  { key: 'name', label: '产品', width: 180 },
  { key: 'operation', label: '运营', width: 80 },
  { key: 'picture', label: '图床', width: 76 },
  { key: 'asin', label: 'ASIN', width: 120 },
  { key: 'link', label: '商品链接', width: 92 },
  { key: 'country_name', label: '国家', width: 80 },
  { key: 'product_status', label: '产品状态', width: 116 },
  { key: 'inventory_status', label: '库存状态', width: 116 },
  { key: 'ad_status', label: '广告状态', width: 116 },
  { key: 'promotion_status', label: '促销状态', width: 116 },
  { key: 'deal_date', label: '活动开始日期', width: 116 },
  { key: 'deal_end_date', label: '活动结束日期', width: 116 },
  { key: 'stock_remark', label: '库存备注', width: 180 },
]

const detailFields: Column[] = [
  { key: 'id', label: 'ID' },
  { key: 'name', label: '产品' },
  { key: 'operation', label: '运营' },
  { key: 'asin', label: 'ASIN' },
  { key: 'seller_sku', label: 'Seller SKU' },
  { key: 'country', label: '国家简称' },
  { key: 'country_name', label: '国家' },
  { key: 'group', label: '小组' },
  { key: 'asin_country', label: 'ASIN+国家' },
  { key: 'status', label: 'Status' },
  { key: 'select_date', label: '接手日期' },
  { key: 'obsolete_date', label: '淘汰日期' },
  { key: 'title', label: '标题' },
  { key: 'point', label: '五点' },
  { key: 'senior_a', label: 'A+' },
  { key: 'deal', label: '活动' },
  { key: 'deal_date', label: '活动开始日期' },
  { key: 'deal_end_date', label: '活动结束日期' },
  { key: 'remark', label: '销售建议' },
  { key: 'stock_remark', label: '库存备注' },
  { key: 'link', label: '链接' },
  { key: 'picture', label: '图床' },
]

const editFields: EditField[] = [
  { key: 'name', label: '产品', type: 'text', maxlength: 255 },
  { key: 'seller_sku', label: 'Seller SKU', type: 'text', maxlength: 50 },
  { key: 'country_name', label: '国家', type: 'text', maxlength: 50 },
  { key: 'product_status', label: '产品状态', type: 'tag-select' },
  { key: 'inventory_status', label: '库存状态', type: 'tag-select' },
  { key: 'ad_status', label: '广告状态', type: 'tag-select' },
  { key: 'promotion_status', label: '促销状态', type: 'tag-select' },
  { key: 'group', label: '小组', type: 'text', maxlength: 20 },
  { key: 'select_date', label: '接手日期', type: 'date' },
  { key: 'obsolete_date', label: '淘汰日期', type: 'date' },
  { key: 'status', label: 'Status', type: 'select' },
  { key: 'title', label: '标题', type: 'text', maxlength: 100 },
  { key: 'point', label: '五点', type: 'text', maxlength: 100 },
  { key: 'senior_a', label: 'A+', type: 'text', maxlength: 100 },
  { key: 'deal', label: '活动', type: 'text', maxlength: 100 },
  { key: 'deal_date', label: '活动开始日期', type: 'text', maxlength: 100 },
  { key: 'deal_end_date', label: '活动结束日期', type: 'text', maxlength: 100 },
  { key: 'remark', label: '销售建议', type: 'textarea', maxlength: 255 },
  { key: 'stock_remark', label: '库存备注', type: 'textarea', maxlength: 1000 },
]

const metricCards = [
  { key: 'senior_a_missing', label: 'A+未创作', hint: 'A+ 字段为“无”' },
  { key: 'deal_active', label: '活动开启', hint: '活动状态为开启' },
  { key: 'title_unmodified', label: '标题未修改', hint: '标题状态为“未修改”' },
]

const statusFieldKeys = ['product_status', 'inventory_status', 'ad_status', 'promotion_status']

const route = useRoute()
const auth = useAuthStore()
const canWrite = computed(() => auth.can('business:write'))

const rows = ref<Row[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')

const search = ref('')
const operation = ref('')
const metric = ref('')
const operationOptions = ref<string[]>([])
const statusTags = ref<StatusTagGroups>({})
const summary = reactive<Record<string, number>>({ senior_a_missing: 0, deal_active: 0, title_unmodified: 0 })

const syncing = ref(false)

const detailVisible = ref(false)
const detailRow = ref<Row | null>(null)

const editVisible = ref(false)
const editSaving = ref(false)
const editError = ref('')
const editRow = ref<Row | null>(null)
const editForm = reactive<Record<string, string>>({})

let searchTimer: number | undefined

function tableCellText(value: unknown, fallback = '暂无') {
  const text = String(value ?? '').trim()
  return text === '' ? fallback : text
}

function statusTag(row: Row, key: string) {
  const value = row?.[key]
  if (value === null || value === undefined || String(value).trim() === '') return null
  const group = statusTags.value[key]
  const tag = (group?.tags ?? []).find((item) => String(item.id) === String(value))
  return tag ?? { id: String(value), tag_name: `未知标签 #${value}`, color: '', status: 0 }
}

function statusTagName(row: Row, key: string) {
  return statusTag(row, key)?.tag_name ?? '暂无'
}

function statusTagClass(row: Row, key: string) {
  const tag = statusTag(row, key)
  if (!tag) return 'tag-empty'
  const group = statusTags.value[key]
  return Number(tag.status) === 1 && Number(group?.status) === 1 ? '' : 'tag-disabled'
}

function tagStyle(color?: string) {
  const value = String(color ?? '').trim()
  let rgb: number[] | null = null
  const match = value.match(/^rgb\s*\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)$/i)
  if (match) rgb = match.slice(1).map((part) => Math.min(255, Number(part)))
  if (!rgb && /^#[0-9a-f]{6}$/i.test(value)) {
    rgb = [1, 3, 5].map((start) => parseInt(value.slice(start, start + 2), 16))
  }
  if (!rgb) return {}
  return {
    color: `rgb(${rgb.join(',')})`,
    borderColor: `rgba(${rgb.join(',')}, 0.45)`,
    backgroundColor: `rgba(${rgb.join(',')}, 0.10)`,
  }
}

async function loadBasicInfo() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchBasicInfo({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      operation: operation.value,
      metric: metric.value,
    })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
    metric.value = result.metric || ''
    Object.assign(summary, { senior_a_missing: 0, deal_active: 0, title_unmodified: 0 }, result.summary ?? {})
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function loadOptions() {
  try {
    const [ops, tags] = await Promise.all([fetchOperations(), fetchStatusTags()])
    operationOptions.value = ops.operations ?? []
    statusTags.value = tags ?? {}
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function scheduleSearch() {
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    page.value = 1
    loadBasicInfo()
  }, 280)
}

function setMetric(next: string) {
  metric.value = metric.value === next ? '' : next
  page.value = 1
  loadBasicInfo()
}

function clearFilters() {
  search.value = ''
  operation.value = ''
  metric.value = ''
  page.value = 1
  loadBasicInfo()
}

function changePageSize() {
  page.value = 1
  loadBasicInfo()
}

function openDetail(row: Row) {
  detailRow.value = row
  detailVisible.value = true
}

function editFromDetail() {
  if (!detailRow.value) return
  const row = detailRow.value
  detailVisible.value = false
  openEdit(row)
}

function openEdit(row: Row) {
  editRow.value = row
  editError.value = ''
  editFields.forEach((field) => {
    editForm[field.key] = row[field.key] === null || row[field.key] === undefined ? '' : String(row[field.key])
  })
  editVisible.value = true
}

function tagOptions(field: string) {
  const group = statusTags.value[field]
  const current = String(editForm[field] ?? '')
  const options = Number(group?.status) === 1
    ? (group?.tags ?? [])
        .filter((tag) => Number(tag.status) === 1)
        .map((tag) => ({ value: String(tag.id), label: tag.tag_name, disabled: false }))
    : []
  if (!current || options.some((option) => option.value === current)) return options
  const currentTag = (group?.tags ?? []).find((tag) => String(tag.id) === current)
  options.push({
    value: current,
    label: currentTag ? `${currentTag.tag_name}（已停用，保留）` : `标签不可用（ID: ${current}，保留）`,
    disabled: true,
  })
  return options
}

async function saveEdit() {
  if (!editRow.value || editSaving.value) return
  const payload: Record<string, unknown> = {}
  editFields.forEach((field) => {
    const next = editForm[field.key] ?? ''
    const original = editRow.value?.[field.key] ?? ''
    if (String(next) !== String(original)) {
      payload[field.key] = next
    }
  })
  if (Object.keys(payload).length === 0) {
    ElMessage.info('没有修改需要保存')
    return
  }
  editSaving.value = true
  editError.value = ''
  try {
    const updated = await updateBasicInfo(editRow.value.id as number, payload)
    const index = rows.value.findIndex((item) => String(item.id) === String(editRow.value?.id))
    if (index !== -1) {
      rows.value[index] = { ...rows.value[index], ...updated }
    }
    editVisible.value = false
    ElMessage.success('商品信息保存成功')
    await loadBasicInfo()
  } catch (error) {
    editError.value = (error as Error).message
  } finally {
    editSaving.value = false
  }
}

async function syncConnectionInfo() {
  if (syncing.value) return
  syncing.value = true
  try {
    const result = await refreshBasicInfo()
    const stats = result.stats ?? {}
    ElMessage.success(
      `刷新完成：新增 ${stats.inserted_rows ?? 0} 条，更新 ${stats.updated_existing_rows ?? 0} 条，淘汰 ${stats.obsoleted_rows ?? 0} 条，恢复 ${stats.reactivated_rows ?? 0} 条`,
    )
    await Promise.all([loadOptions(), loadBasicInfo()])
  } catch (error) {
    ElMessage.error(`连接信息刷新失败：${(error as Error).message}`)
  } finally {
    syncing.value = false
  }
}

const activeMetricLabel = computed(() => metricCards.find((card) => card.key === metric.value)?.label ?? '')

onMounted(async () => {
  const queryMetric = String(route.query.metric ?? '')
  if (queryMetric) {
    metric.value = ['senior_a_missing', 'deal_active', 'title_unmodified'].includes(queryMetric) ? queryMetric : ''
  }
  await loadOptions()
  await loadBasicInfo()
})
</script>

<template>
  <div class="basic-info-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-input
            v-model="search"
            placeholder="搜索产品 / ASIN / SKU / 链接 / 标签…"
            clearable
            class="search-input"
            @input="scheduleSearch"
            @clear="clearFilters"
          />
          <el-select v-model="operation" placeholder="全部运营" clearable class="operation-select" @change="page = 1; loadBasicInfo()">
            <el-option v-for="item in operationOptions" :key="item" :label="item" :value="item" />
          </el-select>
          <el-button v-if="search || operation || metric" plain @click="clearFilters">清除筛选</el-button>
          <span v-if="auth.dataScopeRestricted" class="scope-hint">仅显示本人（{{ auth.dataScopeOperation }}）负责的产品</span>
        </div>
        <div class="toolbar-right">
          <el-button v-if="canWrite" type="primary" :loading="syncing" @click="syncConnectionInfo">刷新连接信息</el-button>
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
        <span v-if="metric" class="metric-active">当前筛选：{{ activeMetricLabel }}</span>
      </div>

      <el-alert v-if="errorMessage" :title="`数据加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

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
            <template v-if="column.key === 'picture'">
              <el-image
                v-if="String(row.picture ?? '').trim()"
                :src="row.picture"
                :preview-src-list="[row.picture]"
                fit="cover"
                class="thumb"
                preview-teleported
              >
                <template #error><span class="thumb-error">×</span></template>
              </el-image>
              <span v-else class="muted">暂无</span>
            </template>
            <template v-else-if="column.key === 'link'">
              <a v-if="String(row.link ?? '').trim()" :href="row.link" target="_blank" rel="noopener noreferrer" class="link">
                打开商品
              </a>
              <span v-else class="muted">暂无</span>
            </template>
            <template v-else-if="statusFieldKeys.includes(column.key)">
              <span
                v-if="statusTag(row, column.key)"
                class="status-tag"
                :class="statusTagClass(row, column.key)"
                :style="tagStyle(statusTag(row, column.key)?.color)"
              >
                {{ statusTagName(row, column.key) }}
              </span>
              <span v-else class="muted">暂无</span>
            </template>
            <template v-else>{{ tableCellText(row[column.key]) }}</template>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button v-if="canWrite" link type="primary" @click="openEdit(row)">编辑</el-button>
          </template>
        </el-table-column>
        <template #empty>没有找到匹配的数据</template>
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
          @current-change="loadBasicInfo"
        />
      </div>
    </el-card>

    <el-dialog v-model="detailVisible" title="商品详情" width="880px" append-to-body>
      <el-descriptions v-if="detailRow" :column="2" border size="small" class="detail-grid">
        <el-descriptions-item v-for="field in detailFields" :key="field.key" :label="field.label">
          <a v-if="field.key === 'link' && detailRow.link" :href="detailRow.link" target="_blank" rel="noopener noreferrer">{{ detailRow.link }}</a>
          <el-image
            v-else-if="field.key === 'picture' && detailRow.picture"
            :src="detailRow.picture"
            :preview-src-list="[detailRow.picture]"
            fit="cover"
            class="detail-image"
            preview-teleported
          />
          <span v-else>{{ tableCellText(detailRow[field.key]) }}</span>
        </el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button v-if="canWrite" type="primary" @click="editFromDetail">编辑</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editVisible" title="编辑商品信息" width="760px" append-to-body>
      <el-alert v-if="editError" :title="`保存失败：${editError}`" type="error" show-icon :closable="false" class="edit-error" />
      <el-form label-width="120px" class="edit-form">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="ASIN">
              <el-input :model-value="editRow?.asin ?? ''" disabled />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="ASIN+国家">
              <el-input :model-value="editRow?.asin_country ?? ''" disabled />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="12">
          <el-col v-for="field in editFields" :key="field.key" :span="field.type === 'textarea' ? 24 : 12">
            <el-form-item :label="field.label">
              <el-select v-if="field.type === 'tag-select'" v-model="editForm[field.key]" clearable placeholder="请选择标签" class="full">
                <el-option
                  v-for="option in tagOptions(field.key)"
                  :key="option.value"
                  :label="option.label"
                  :value="option.value"
                  :disabled="option.disabled"
                />
              </el-select>
              <el-select v-else-if="field.type === 'select'" v-model="editForm[field.key]" class="full">
                <el-option label="正常" value="1" />
                <el-option label="淘汰" value="0" />
              </el-select>
              <el-date-picker
                v-else-if="field.type === 'date'"
                v-model="editForm[field.key]"
                type="date"
                value-format="YYYY-MM-DD"
                placeholder="选择日期"
                class="full"
              />
              <el-input
                v-else-if="field.type === 'textarea'"
                v-model="editForm[field.key]"
                type="textarea"
                :rows="2"
                :maxlength="field.maxlength"
                show-word-limit
              />
              <el-input
                v-else
                v-model="editForm[field.key]"
                :maxlength="field.maxlength"
                show-word-limit
              />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button :disabled="editSaving" @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSaving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.basic-info-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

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

.search-input {
  width: 300px;
}

.operation-select {
  width: 150px;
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
  color: #2f6fed;
  font-size: 13px;
}

.metric-chip.active {
  border-color: #2f6fed;
  background: #ecf3ff;
  color: #2f6fed;
}

.metric-active {
  font-size: 12px;
  color: #909399;
}

.scope-hint {
  font-size: 12px;
  color: #b26a00;
}

.thumb {
  width: 46px;
  height: 46px;
  border-radius: 4px;
  background: #f5f7fa;
}

.thumb-error {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: #c0c4cc;
}

.link {
  color: #2f6fed;
  text-decoration: none;
}

.link:hover {
  text-decoration: underline;
}

.muted {
  color: #c0c4cc;
}

.status-tag {
  display: inline-block;
  padding: 1px 8px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: #f4f6f8;
  color: #606266;
  font-size: 12px;
  line-height: 18px;
}

.tag-empty {
  color: #c0c4cc;
  background: transparent;
}

.tag-disabled {
  opacity: 0.55;
  text-decoration: line-through;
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

.detail-grid {
  max-height: 60vh;
  overflow: auto;
}

.detail-image {
  width: 90px;
  height: 90px;
  border-radius: 4px;
}

.edit-form {
  max-height: 62vh;
  overflow: auto;
  padding-right: 6px;
}

.edit-error {
  margin-bottom: 10px;
}

.full {
  width: 100%;
}
</style>