<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  createProduct,
  deleteProduct,
  fetchCategories,
  fetchProducts,
  updateProduct,
} from '@/api/product'
import type { Product, ProductForm, ProductQuery } from '@/types/api'

const loading = ref(false)
const rows = ref<Product[]>([])
const total = ref(0)
const categories = ref<string[]>([])

const query = reactive<ProductQuery>({
  page: 1,
  size: 10,
  keyword: '',
  category: '',
  minPrice: undefined,
  maxPrice: undefined,
  sortField: 'createdAt',
  sortOrder: 'desc',
})

const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<ProductForm>(emptyForm())

const rules: FormRules<ProductForm> = {
  asin: [
    { required: true, message: '请输入 ASIN', trigger: 'blur' },
    { pattern: /^[A-Z0-9]{10}$/, message: 'ASIN 必须是 10 位大写字母或数字', trigger: 'blur' },
  ],
  title: [{ required: true, message: '请输入商品标题', trigger: 'blur' }],
}

function emptyForm(): ProductForm {
  return {
    asin: '',
    title: '',
    brand: '',
    category: '',
    price: undefined,
    rating: undefined,
    reviewCount: undefined,
    seller: '',
    bsr: undefined,
  }
}

async function loadData() {
  loading.value = true
  try {
    const page = await fetchProducts({ ...query })
    rows.value = page.records
    total.value = page.total
  } catch {
    // 错误提示已在 request() 中统一处理
  } finally {
    loading.value = false
  }
}

async function loadCategories() {
  try {
    categories.value = await fetchCategories()
  } catch {
    categories.value = []
  }
}

function handleSearch() {
  query.page = 1
  loadData()
}

function handleReset() {
  Object.assign(query, {
    page: 1,
    size: 10,
    keyword: '',
    category: '',
    minPrice: undefined,
    maxPrice: undefined,
    sortField: 'createdAt',
    sortOrder: 'desc',
  })
  loadData()
}

function handleSortChange({ prop, order }: { prop: string; order: string | null }) {
  query.sortField = order ? prop : 'createdAt'
  query.sortOrder = order === 'ascending' ? 'asc' : 'desc'
  loadData()
}

function handlePageChange(page: number) {
  query.page = page
  loadData()
}

function handleSizeChange(size: number) {
  query.size = size
  query.page = 1
  loadData()
}

function openCreate() {
  editingId.value = null
  Object.assign(form, emptyForm())
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(row: Product) {
  editingId.value = row.id ?? null
  Object.assign(form, {
    asin: row.asin,
    title: row.title,
    brand: row.brand ?? '',
    category: row.category ?? '',
    price: row.price ?? undefined,
    rating: row.rating ?? undefined,
    reviewCount: row.reviewCount ?? undefined,
    seller: row.seller ?? '',
    bsr: row.bsr ?? undefined,
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function handleSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    const payload: ProductForm = { ...form }
    if (editingId.value === null) {
      await createProduct(payload)
      ElMessage.success('新增成功')
    } else {
      await updateProduct(editingId.value, payload)
      ElMessage.success('保存成功')
    }
    dialogVisible.value = false
    await Promise.all([loadData(), loadCategories()])
  } catch {
    // 错误提示已在 request() 中统一处理
  } finally {
    submitting.value = false
  }
}

async function handleDelete(row: Product) {
  if (!row.id) return
  try {
    await ElMessageBox.confirm(`确认删除「${row.title}」？`, '删除确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteProduct(row.id)
    ElMessage.success('已删除')
    if (rows.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
    await Promise.all([loadData(), loadCategories()])
  } catch {
    // 错误提示已在 request() 中统一处理
  }
}

function formatPrice(value?: number | null) {
  return value === null || value === undefined ? '-' : `$${Number(value).toFixed(2)}`
}

function formatNumber(value?: number | null) {
  return value === null || value === undefined ? '-' : value.toLocaleString('en-US')
}

onMounted(() => {
  loadData()
  loadCategories()
})
</script>

<template>
  <el-card shadow="never" class="page-card">
    <el-form :inline="true" class="toolbar" @submit.prevent>
      <el-form-item label="关键词">
        <el-input
          v-model="query.keyword"
          placeholder="ASIN / 标题 / 品牌"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        />
      </el-form-item>
      <el-form-item label="类目">
        <el-select v-model="query.category" placeholder="全部" clearable style="width: 160px">
          <el-option v-for="item in categories" :key="item" :label="item" :value="item" />
        </el-select>
      </el-form-item>
      <el-form-item label="价格">
        <el-input-number
          v-model="query.minPrice"
          :min="0"
          :controls="false"
          placeholder="最低"
          style="width: 90px"
        />
        <span class="range-sep">-</span>
        <el-input-number
          v-model="query.maxPrice"
          :min="0"
          :controls="false"
          placeholder="最高"
          style="width: 90px"
        />
      </el-form-item>
      <el-form-item>
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </el-form-item>
      <el-form-item class="toolbar-right">
        <el-button type="primary" plain @click="openCreate">新增商品</el-button>
      </el-form-item>
    </el-form>

    <el-table
      v-loading="loading"
      :data="rows"
      border
      stripe
      row-key="id"
      @sort-change="handleSortChange"
    >
      <el-table-column prop="asin" label="ASIN" width="120" fixed />
      <el-table-column prop="title" label="标题" min-width="260" show-overflow-tooltip />
      <el-table-column prop="brand" label="品牌" width="120" show-overflow-tooltip />
      <el-table-column prop="category" label="类目" width="140" show-overflow-tooltip />
      <el-table-column prop="price" label="价格" width="110" align="right" sortable="custom">
        <template #default="{ row }">{{ formatPrice(row.price) }}</template>
      </el-table-column>
      <el-table-column prop="rating" label="评分" width="90" align="center" sortable="custom" />
      <el-table-column
        prop="reviewCount"
        label="评论数"
        width="110"
        align="right"
        sortable="custom"
      >
        <template #default="{ row }">{{ formatNumber(row.reviewCount) }}</template>
      </el-table-column>
      <el-table-column prop="bsr" label="BSR" width="100" align="right" sortable="custom">
        <template #default="{ row }">{{ formatNumber(row.bsr) }}</template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" width="170" sortable="custom" />
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="handleDelete(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <el-empty description="暂无数据" />
      </template>
    </el-table>

    <div class="pagination">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>
  </el-card>

  <el-dialog
    v-model="dialogVisible"
    :title="editingId === null ? '新增商品' : '编辑商品'"
    width="620px"
    destroy-on-close
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
      <el-form-item label="ASIN" prop="asin">
        <el-input v-model="form.asin" maxlength="10" placeholder="10 位大写字母或数字" />
      </el-form-item>
      <el-form-item label="标题" prop="title">
        <el-input v-model="form.title" type="textarea" :rows="2" maxlength="500" show-word-limit />
      </el-form-item>
      <el-form-item label="品牌" prop="brand">
        <el-input v-model="form.brand" maxlength="100" />
      </el-form-item>
      <el-form-item label="类目" prop="category">
        <el-select v-model="form.category" filterable allow-create clearable style="width: 100%">
          <el-option v-for="item in categories" :key="item" :label="item" :value="item" />
        </el-select>
      </el-form-item>
      <el-form-item label="价格" prop="price">
        <el-input-number
          v-model="form.price"
          :min="0"
          :precision="2"
          :step="1"
          :controls="false"
          style="width: 160px"
        />
      </el-form-item>
      <el-form-item label="评分" prop="rating">
        <el-input-number
          v-model="form.rating"
          :min="0"
          :max="5"
          :precision="1"
          :step="0.1"
          :controls="false"
          style="width: 120px"
        />
      </el-form-item>
      <el-form-item label="评论数" prop="reviewCount">
        <el-input-number v-model="form.reviewCount" :min="0" :controls="false" style="width: 160px" />
      </el-form-item>
      <el-form-item label="卖家" prop="seller">
        <el-input v-model="form.seller" maxlength="200" />
      </el-form-item>
      <el-form-item label="BSR" prop="bsr">
        <el-input-number v-model="form.bsr" :min="1" :controls="false" style="width: 160px" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="dialogVisible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="handleSubmit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.page-card {
  border-radius: 6px;
}

.toolbar {
  margin-bottom: 4px;
}

.toolbar-right {
  margin-left: auto;
  margin-right: 0;
}

.range-sep {
  margin: 0 6px;
  color: #909399;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
