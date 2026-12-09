<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { completeTodo, createTodo, fetchTodoList } from '@/api/todo'
import { useAuthStore } from '@/stores/auth'
import type { Row } from '@/types/business'

const route = useRoute()
const auth = useAuthStore()
const canWrite = auth.can('business:write')

const rows = ref<Row[]>([])
const total = ref(0)
const metric = ref('')
const loading = ref(false)
const errorMessage = ref('')

const createVisible = ref(false)
const saving = ref(false)
const saveError = ref('')
const completingId = ref<number | string | null>(null)

const importantLabels: Record<string, string> = {
  '1': '低',
  '2': '普通',
  '3': '中',
  '4': '高',
  '5': '紧急',
}

function today() {
  const now = new Date()
  return new Date(now.getTime() - now.getTimezoneOffset() * 60000).toISOString().slice(0, 10)
}

const form = reactive({
  create_date: today(),
  content: '',
  status: '0',
  end_date: '',
  important: '3',
  remark: '',
})

function formatImportance(value: unknown) {
  return importantLabels[String(value ?? '').trim()] ?? '未设置'
}

function statusText(value: unknown) {
  return String(value ?? '').trim() === '1' ? '已完成' : '未完成'
}

async function loadTodoList() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchTodoList(metric.value)
    rows.value = result.rows ?? []
    total.value = result.total ?? 0
    metric.value = result.metric ?? ''
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

function togglePending() {
  metric.value = metric.value === 'pending' ? '' : 'pending'
  loadTodoList()
}

function openCreate() {
  Object.assign(form, {
    create_date: today(),
    content: '',
    status: '0',
    end_date: '',
    important: '3',
    remark: '',
  })
  saveError.value = ''
  createVisible.value = true
}

async function save() {
  if (saving.value) return
  if (!form.content.trim()) {
    saveError.value = '事项内容不能为空'
    return
  }
  saving.value = true
  saveError.value = ''
  try {
    const result = await createTodo({ ...form })
    createVisible.value = false
    ElMessage.success(result.message || '待办事项新增成功')
    await loadTodoList()
  } catch (error) {
    saveError.value = (error as Error).message
  } finally {
    saving.value = false
  }
}

async function markComplete(row: Row) {
  if (completingId.value !== null) return
  completingId.value = row.id as number
  try {
    const result = await completeTodo(row.id as number)
    ElMessage.success(result.message || '待办事项已完成')
    await loadTodoList()
  } catch (error) {
    ElMessage.error(`操作失败：${(error as Error).message}`)
  } finally {
    completingId.value = null
  }
}

onMounted(async () => {
  const queryMetric = String(route.query.metric ?? '')
  if (queryMetric === 'pending') {
    metric.value = 'pending'
  }
  await loadTodoList()
})
</script>

<template>
  <div class="todo-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <div class="toolbar-left">
          <button type="button" class="metric-chip" :class="{ active: metric === 'pending' }" @click="togglePending">
            <span>待办数（未完成）</span>
            <strong>{{ total }}</strong>
          </button>
          <span class="caption">按完成状态、重要程度、截止日期排序</span>
        </div>
        <el-button v-if="canWrite" type="primary" @click="openCreate">新增待办</el-button>
      </div>

      <el-alert v-if="errorMessage" :title="`待办事项加载失败：${errorMessage}`" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe class="todo-table">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="content" label="事项内容" min-width="300" show-overflow-tooltip />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <span class="todo-status" :class="String(row.status) === '1' ? 'done' : 'pending'">{{ statusText(row.status) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="重要程度" width="100">
          <template #default="{ row }">{{ formatImportance(row.important) }}</template>
        </el-table-column>
        <el-table-column prop="create_date" label="创建日期" width="110" />
        <el-table-column prop="end_date" label="截止日期" width="110" />
        <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row.remark ?? '').trim() || '暂无' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="String(row.status) !== '1' && canWrite"
              link
              type="primary"
              :loading="completingId !== null && completingId === row.id"
              @click="markComplete(row)"
            >
              完成
            </el-button>
            <span v-else-if="String(row.status) === '1'" class="muted">已完成</span>
          </template>
        </el-table-column>
        <template #empty>暂无待办事项</template>
      </el-table>
    </el-card>

    <el-dialog v-model="createVisible" title="新增待办事项" width="560px" append-to-body>
      <el-alert v-if="saveError" :title="`保存失败：${saveError}`" type="error" show-icon :closable="false" class="dialog-error" />
      <el-form label-width="96px">
        <el-form-item label="事项内容" required>
          <el-input v-model="form.content" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="填写待办事项" />
        </el-form-item>
        <el-form-item label="重要程度">
          <el-select v-model="form.important" class="full">
            <el-option label="低" value="1" />
            <el-option label="普通" value="2" />
            <el-option label="中" value="3" />
            <el-option label="高" value="4" />
            <el-option label="紧急" value="5" />
          </el-select>
        </el-form-item>
        <el-form-item label="创建日期">
          <el-date-picker v-model="form.create_date" type="date" value-format="YYYY-MM-DD" class="full" />
        </el-form-item>
        <el-form-item label="截止日期">
          <el-date-picker v-model="form.end_date" type="date" value-format="YYYY-MM-DD" clearable class="full" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="1000" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.panel :deep(.el-card__body) {
  padding: 14px 16px;
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.caption {
  font-size: 12px;
  color: #909399;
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

.todo-table {
  margin-bottom: 4px;
}

.todo-status.done {
  color: #12a150;
}

.todo-status.pending {
  color: #d48806;
}

.muted {
  color: #c0c4cc;
}

.dialog-error {
  margin-bottom: 10px;
}

.full {
  width: 100%;
}
</style>