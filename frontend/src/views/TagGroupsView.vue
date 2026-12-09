<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createTagGroup, deactivateTagGroup, fetchTagGroups, updateTagGroup } from '@/api/settings'
import type { Row } from '@/types/business'

const rows = ref<Row[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')
const search = ref('')

const formVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const saveError = ref('')

const form = reactive({
  group_name: '',
  sort_no: 0,
  status: 1,
  remark: '',
})

async function loadGroups() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchTagGroups({ page: page.value, page_size: pageSize.value, search: search.value })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function changePageSize() {
  page.value = 1
  loadGroups()
}

function openForm(row: Row | null = null) {
  editingId.value = row ? Number(row.id) : null
  Object.assign(form, row
    ? { group_name: row.group_name ?? '', sort_no: Number(row.sort_no ?? 0), status: Number(row.status ?? 1), remark: row.remark ?? '' }
    : { group_name: '', sort_no: 0, status: 1, remark: '' })
  saveError.value = ''
  formVisible.value = true
}

async function save() {
  if (saving.value) return
  saving.value = true
  saveError.value = ''
  try {
    if (editingId.value !== null) {
      await updateTagGroup(editingId.value, { ...form })
      ElMessage.success('标签组已更新')
    } else {
      await createTagGroup({ ...form })
      ElMessage.success('标签组已新增')
    }
    formVisible.value = false
    await loadGroups()
  } catch (error) {
    saveError.value = (error as Error).message
  } finally {
    saving.value = false
  }
}

async function deactivate(row: Row) {
  if (!row || Number(row.status) === 0) return
  try {
    await ElMessageBox.confirm(`确定停用标签组“${row.group_name}”吗？记录会保留在数据库中。`, '停用标签组', {
      type: 'warning',
      confirmButtonText: '停用',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deactivateTagGroup(row.id as number)
    ElMessage.success('标签组已停用')
    await loadGroups()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

onMounted(loadGroups)
</script>

<template>
  <div class="settings-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <el-input v-model="search" placeholder="搜索标签组名称 / 备注" clearable class="search-input" @keyup.enter="page = 1; loadGroups()" @clear="page = 1; loadGroups()" />
        <div class="toolbar-right">
          <el-button plain @click="page = 1; loadGroups()">查询</el-button>
          <el-button type="primary" @click="openForm()">新增标签组</el-button>
        </div>
      </div>

      <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="group_name" label="标签组名称" min-width="180" />
        <el-table-column prop="sort_no" label="排序" width="90" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="Number(row.status) === 1 ? 'success' : 'info'" size="small">
              {{ Number(row.status) === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row.remark ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column prop="create_time" label="创建时间" width="170" />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openForm(row)">编辑</el-button>
            <el-button link type="danger" :disabled="Number(row.status) === 0" @click="deactivate(row)">停用</el-button>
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
          @current-change="loadGroups"
        />
      </div>
    </el-card>

    <el-dialog v-model="formVisible" :title="editingId !== null ? '编辑标签组' : '新增标签组'" width="520px" append-to-body>
      <el-alert v-if="saveError" :title="`保存失败：${saveError}`" type="error" show-icon :closable="false" class="dialog-error" />
      <el-form label-width="96px">
        <el-form-item label="标签组名称" required>
          <el-input v-model="form.group_name" maxlength="64" show-word-limit placeholder="如：产品状态" />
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
</style>