<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  createOperationLog,
  fetchOperationLogs,
  fetchOperationOptions,
  updateOperationLog,
} from '@/api/oplog'
import { useAuthStore } from '@/stores/auth'
import type { OperationProductOption, OperationTypeOption, Row } from '@/types/business'

const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<Row[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')

const search = ref('')
const typeFilter = ref('')

const types = ref<OperationTypeOption[]>([])
const products = ref<OperationProductOption[]>([])

const formVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const saveError = ref('')

const form = reactive({
  asin_country: '',
  tag_id: '' as string,
  remark: '',
  operate_date: '',
})

let searchTimer: number | undefined

function today() {
  const now = new Date()
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}

const productLabel = (product: OperationProductOption) =>
  `${product.name || product.asin} · ${product.asin} · ${product.country_name || ''}`

const productQuery = ref('')

const filteredProducts = computed(() => {
  const keyword = productQuery.value.trim().toLowerCase()
  if (!keyword) return products.value
  return products.value.filter((product) =>
    [product.name, product.asin, product.country_name]
      .some((value) => String(value ?? '').toLowerCase().includes(keyword)),
  )
})

function searchProducts(query: string) {
  productQuery.value = query
  if (form.asin_country && !products.value.some((product) => product.asin_country === form.asin_country && productLabel(product) === query)) {
    form.asin_country = ''
  }
}

function tagStyle(color?: string) {
  const value = String(color ?? '').trim()
  const match = value.match(/^rgb\s*\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)$/i)
  let rgb: number[] | null = null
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

async function loadLogs() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchOperationLogs({
      page: page.value,
      page_size: pageSize.value,
      search: search.value,
      tag_id: typeFilter.value,
    })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function loadOptions() {
  try {
    const result = await fetchOperationOptions()
    types.value = result.types ?? []
    products.value = result.products ?? []
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function scheduleSearch() {
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => {
    page.value = 1
    loadLogs()
  }, 300)
}

function changePageSize() {
  page.value = 1
  loadLogs()
}

function openCreate() {
  editingId.value = null
  form.asin_country = ''
  form.tag_id = types.value[0] ? String(types.value[0].id) : ''
  form.remark = ''
  form.operate_date = today()
  productQuery.value = ''
  saveError.value = ''
  formVisible.value = true
}

function openEdit(row: Row) {
  editingId.value = Number(row.id)
  form.asin_country = String(row.asin_country ?? '')
  form.tag_id = String(row.tag_id ?? '')
  form.remark = String(row.remark ?? '')
  form.operate_date = String(row.operate_date ?? '').slice(0, 10)
  const product = products.value.find((item) => item.asin_country === form.asin_country)
  productQuery.value = product ? productLabel(product) : form.asin_country
  saveError.value = ''
  formVisible.value = true
}

async function save() {
  if (saving.value) return
  if (!form.asin_country) {
    saveError.value = '请从搜索结果中选择商品'
    return
  }
  saving.value = true
  saveError.value = ''
  try {
    const payload = { ...form, tag_id: Number(form.tag_id) }
    if (editingId.value !== null) {
      await updateOperationLog(editingId.value, payload)
      ElMessage.success('商品操作记录已更新')
    } else {
      await createOperationLog(payload)
      ElMessage.success('商品操作记录已新增')
    }
    formVisible.value = false
    await loadLogs()
  } catch (error) {
    saveError.value = (error as Error).message
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  await loadOptions()
  await loadLogs()
})
</script>

<template>
  <div class="oplog-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <el-input v-model="search" placeholder="搜索产品 / ASIN / 操作类型 / 备注…" clearable class="search-input" @input="scheduleSearch" />
          <el-select v-model="typeFilter" placeholder="全部操作类型" clearable class="type-select" @change="page = 1; loadLogs()">
            <el-option v-for="item in types" :key="item.id" :label="item.tag_name" :value="String(item.id)" />
          </el-select>
        </div>
        <div class="toolbar-right">
          <span v-if="auth.dataScopeRestricted" class="scope-hint">数据范围：仅本人（{{ auth.dataScopeOperation }}）</span>
          <el-button v-if="canWrite" type="primary" @click="openCreate">新增操作记录</el-button>
        </div>
      </div>

      <el-alert v-if="errorMessage" :title="`商品操作记录加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe height="calc(100vh - 300px)">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column label="图床" width="70">
          <template #default="{ row }">
            <el-image v-if="String(row.picture ?? '').trim()" :src="row.picture" :preview-src-list="[row.picture]" fit="cover" class="thumb" preview-teleported>
              <template #error><span class="thumb-error">×</span></template>
            </el-image>
            <span v-else class="muted">暂无</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="产品" width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row.name ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column prop="asin" label="ASIN" width="120" />
        <el-table-column prop="asin_country" label="ASIN+国家" width="160" show-overflow-tooltip />
        <el-table-column label="操作类型" width="120">
          <template #default="{ row }">
            <span class="op-tag" :style="tagStyle(row.operation_type_color)">{{ row.operation_type }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row.remark ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column prop="operate_date" label="操作日期" width="110" />
        <el-table-column prop="create_time" label="创建时间" width="160" />
        <el-table-column v-if="canWrite" label="操作" width="90" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          </template>
        </el-table-column>
        <template #empty>暂无商品操作记录</template>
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
          @current-change="loadLogs"
        />
      </div>
    </el-card>

    <el-dialog v-model="formVisible" :title="editingId !== null ? '编辑商品操作记录' : '新增商品操作记录'" width="600px" append-to-body>
      <el-alert v-if="saveError" :title="`保存失败：${saveError}`" type="error" show-icon :closable="false" class="dialog-error" />
      <el-form label-width="96px">
        <el-form-item label="商品" required>
          <el-select
            v-model="form.asin_country"
            filterable
            remote
            :remote-method="searchProducts"
            placeholder="输入产品名 / ASIN / 国家搜索"
            class="full"
          >
            <el-option
              v-for="product in filteredProducts"
              :key="product.asin_country"
              :label="productLabel(product)"
              :value="product.asin_country"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="操作类型" required>
          <el-select v-model="form.tag_id" placeholder="请选择操作类型" class="full">
            <el-option v-for="item in types" :key="item.id" :label="item.tag_name" :value="String(item.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="操作日期" required>
          <el-date-picker v-model="form.operate_date" type="date" value-format="YYYY-MM-DD" class="full" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="4" maxlength="4000" show-word-limit placeholder="记录本次操作的细节" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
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

.search-input {
  width: 300px;
}

.type-select {
  width: 160px;
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.scope-hint {
  font-size: 12px;
  color: #b26a00;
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

.op-tag {
  display: inline-block;
  padding: 1px 8px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: #f4f6f8;
  color: #606266;
  font-size: 12px;
  line-height: 18px;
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

.dialog-error {
  margin-bottom: 10px;
}

.full {
  width: 100%;
}
</style>