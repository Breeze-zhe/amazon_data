<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createTag,
  deactivateTag,
  fetchTagGroups,
  fetchTags,
  updateTag,
} from '@/api/settings'
import { useAuthStore } from '@/stores/auth'
import type { Row } from '@/types/business'

const auth = useAuthStore()

const rows = ref<Row[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')
const search = ref('')

const groupOptions = ref<Row[]>([])

const formVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const saveError = ref('')

const form = reactive({
  group_id: '' as string,
  tag_name: '',
  sort_no: 0,
  status: 1,
  remark: '',
})
const colorHex = ref('#147d92')

function rgbToHex(value: unknown): string {
  const text = String(value ?? '').trim()
  const match = text.match(/^(?:RGB)?\s*\(?\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3})\s*\)?$/i)
  if (match) {
    return `#${match.slice(1).map((part) => Math.min(255, Number(part)).toString(16).padStart(2, '0')).join('')}`
  }
  if (/^#[0-9a-f]{6}$/i.test(text)) return text
  return '#147d92'
}

function hexToRgb(hex: string) {
  const normalized = /^#[0-9a-f]{6}$/i.test(hex) ? hex : '#147d92'
  return `RGB(${parseInt(normalized.slice(1, 3), 16)},${parseInt(normalized.slice(3, 5), 16)},${parseInt(normalized.slice(5, 7), 16)})`
}

function canEdit(row: Row) {
  // 管理员/只读不受数据范围限制（只读没有 tag:write 权限，根本进不来）
  if (!auth.dataScopeRestricted) return true
  const operation = String(row.operation ?? '').trim()
  // 运营：只能改/停用自己创建的标签，全局标签（operation 为空）只读
  return Boolean(operation) && operation === auth.user?.username
}

async function loadTags() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchTags({ page: page.value, page_size: pageSize.value, search: search.value })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function loadGroupOptions() {
  try {
    const result = await fetchTagGroups({ page: 1, page_size: 200 })
    groupOptions.value = result.rows.filter((group) => Number(group.status) === 1)
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function changePageSize() {
  page.value = 1
  loadTags()
}

async function openForm(row: Row | null = null) {
  saveError.value = ''
  await loadGroupOptions()
  editingId.value = row ? Number(row.id) : null
  if (row) {
    Object.assign(form, {
      group_id: String(row.group_id ?? ''),
      tag_name: row.tag_name ?? '',
      sort_no: Number(row.sort_no ?? 0),
      status: Number(row.status ?? 1),
      remark: row.remark ?? '',
    })
    colorHex.value = rgbToHex(row.color)
  } else {
    Object.assign(form, {
      group_id: groupOptions.value[0] ? String(groupOptions.value[0].id) : '',
      tag_name: '',
      sort_no: 0,
      status: 1,
      remark: '',
    })
    colorHex.value = '#147d92'
  }
  formVisible.value = true
}

async function save() {
  if (saving.value) return
  saving.value = true
  saveError.value = ''
  try {
    const payload = { ...form, color: hexToRgb(colorHex.value) }
    if (editingId.value !== null) {
      await updateTag(editingId.value, payload)
      ElMessage.success('标签已更新')
    } else {
      await createTag(payload)
      ElMessage.success('标签已新增')
    }
    formVisible.value = false
    await loadTags()
  } catch (error) {
    saveError.value = (error as Error).message
  } finally {
    saving.value = false
  }
}

async function deactivate(row: Row) {
  if (!row || Number(row.status) === 0) return
  try {
    await ElMessageBox.confirm(`确定停用标签“${row.tag_name}”吗？记录会保留在数据库中。`, '停用标签', {
      type: 'warning',
      confirmButtonText: '停用',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deactivateTag(row.id as number)
    ElMessage.success('标签已停用')
    await loadTags()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(loadTags)
</script>

<template>
  <div class="settings-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <el-input v-model="search" placeholder="搜索标签 / 标签组 / 颜色 / 备注" clearable class="search-input" @keyup.enter="page = 1; loadTags()" @clear="page = 1; loadTags()" />
        <div class="toolbar-right">
          <el-button plain @click="page = 1; loadTags()">查询</el-button>
          <el-button type="primary" @click="openForm()">新增标签</el-button>
        </div>
      </div>

      <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="tag_name" label="标签名称" min-width="160" />
        <el-table-column label="所属标签组" min-width="150">
          <template #default="{ row }">{{ String(row.group_name ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column label="颜色" width="150">
          <template #default="{ row }">
            <span class="color-cell">
              <span class="swatch" :style="{ backgroundColor: rgbToHex(row.color) }"></span>
              {{ String(row.color ?? '').trim() || '—' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="所属运营" width="120">
          <template #default="{ row }">{{ String(row.operation ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column prop="sort_no" label="排序" width="90" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="Number(row.status) === 1 ? 'success' : 'info'" size="small">
              {{ Number(row.status) === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row.remark ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column prop="create_time" label="创建时间" width="170" />
        <el-table-column label="操作" width="150" fixed="right">
          <template #default="{ row }">
            <template v-if="canEdit(row)">
              <el-button link type="primary" @click="openForm(row)">编辑</el-button>
              <el-button link type="danger" :disabled="Number(row.status) === 0" @click="deactivate(row)">停用</el-button>
            </template>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <template #empty>暂无数据</template>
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
          @current-change="loadTags"
        />
      </div>
    </el-card>

    <el-dialog v-model="formVisible" :title="editingId !== null ? '编辑标签' : '新增标签'" width="540px" append-to-body>
      <el-alert v-if="saveError" :title="`保存失败：${saveError}`" type="error" show-icon :closable="false" class="dialog-error" />
      <el-form label-width="96px">
        <el-form-item label="所属标签组" required>
          <el-select v-model="form.group_id" placeholder="请选择标签组" class="full">
            <el-option v-for="group in groupOptions" :key="group.id" :label="group.group_name" :value="String(group.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="标签名称" required>
          <el-input v-model="form.tag_name" maxlength="64" show-word-limit />
        </el-form-item>
        <el-form-item label="颜色">
          <el-color-picker v-model="colorHex" />
          <span class="color-preview">{{ hexToRgb(colorHex) }}</span>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort_no" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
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
  margin-bottom: 12px;
}

.toolbar-right {
  display: flex;
  gap: 8px;
}

.search-input {
  width: 280px;
}

.color-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #606266;
}

.swatch {
  width: 14px;
  height: 14px;
  border-radius: 3px;
  border: 1px solid #dcdfe6;
}

.color-preview {
  margin-left: 10px;
  font-size: 12px;
  color: #909399;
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