<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createUser, deactivateUser, fetchRoles, fetchUsers, updateUser } from '@/api/users'
import { useAuthStore } from '@/stores/auth'
import type { RoleOption, UserRow } from '@/types/auth'

const auth = useAuthStore()

const rows = ref<UserRow[]>([])
const roles = ref<RoleOption[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(50)
const totalPages = ref(1)
const loading = ref(false)
const errorMessage = ref('')
const search = ref('')

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const saveError = ref('')

const form = reactive({
  username: '',
  password: '',
  real_name: '',
  status: 1,
  remark: '',
  role_ids: [] as number[],
})

const dialogTitle = computed(() => (editingId.value === null ? '新增用户' : '编辑用户'))

async function loadUsers() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchUsers({ page: page.value, page_size: pageSize.value, search: search.value })
    rows.value = result.rows
    total.value = result.total
    totalPages.value = result.total_pages
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}

async function loadRoles() {
  try {
    const result = await fetchRoles()
    roles.value = result.roles.filter((role) => Number(role.status) === 1)
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function changePageSize() {
  page.value = 1
  loadUsers()
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    username: '',
    password: '',
    real_name: '',
    status: 1,
    remark: '',
    role_ids: roles.value.length ? [roles.value[roles.value.length - 1].id] : [],
  })
  saveError.value = ''
  dialogVisible.value = true
}

function openEdit(row: UserRow) {
  editingId.value = row.id
  Object.assign(form, {
    username: row.username,
    password: '',
    real_name: row.real_name ?? '',
    status: Number(row.status),
    remark: row.remark ?? '',
    role_ids: (row.roles ?? []).map((role) => Number(role.id)),
  })
  saveError.value = ''
  dialogVisible.value = true
}

async function save() {
  if (saving.value) return
  saveError.value = ''
  if (editingId.value === null && !/^[A-Za-z0-9_.\-\u4e00-\u9fa5]{2,64}$/.test(form.username.trim())) {
    saveError.value = '用户名需为 2-64 位中文、字母、数字、下划线、点或短横线'
    return
  }
  if (editingId.value === null && form.password.length < 6) {
    saveError.value = '密码长度至少 6 位'
    return
  }
  if (editingId.value !== null && form.password && form.password.length < 6) {
    saveError.value = '新密码长度至少 6 位'
    return
  }
  if (!form.role_ids.length) {
    saveError.value = '请至少选择一个角色'
    return
  }

  saving.value = true
  try {
    if (editingId.value === null) {
      await createUser({
        username: form.username.trim(),
        password: form.password,
        real_name: form.real_name.trim(),
        status: form.status,
        remark: form.remark.trim(),
        role_ids: form.role_ids,
      })
      ElMessage.success('用户已新增')
    } else {
      const payload: Record<string, unknown> = {
        real_name: form.real_name.trim(),
        status: form.status,
        remark: form.remark.trim(),
        role_ids: form.role_ids,
      }
      if (form.password) payload.password = form.password
      await updateUser(editingId.value, payload)
      ElMessage.success('用户已更新')
    }
    dialogVisible.value = false
    await loadUsers()
  } catch (error) {
    saveError.value = (error as Error).message
  } finally {
    saving.value = false
  }
}

async function deactivate(row: UserRow) {
  if (row.id === auth.user?.id) {
    ElMessage.warning('不能停用当前登录账号')
    return
  }
  try {
    await ElMessageBox.confirm(`确定停用账号“${row.username}”吗？停用后该账号立即无法登录。`, '停用用户', {
      type: 'warning',
      confirmButtonText: '停用',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await deactivateUser(row.id)
    ElMessage.success('账号已停用')
    await loadUsers()
  } catch (error) {
    ElMessage.error((error as Error).message)
  }
}

function roleNames(row: UserRow) {
  return (row.roles ?? []).map((role) => role.role_name)
}

onMounted(async () => {
  await Promise.all([loadRoles(), loadUsers()])
})
</script>

<template>
  <div class="user-page">
    <el-card shadow="never" class="panel">
      <div class="toolbar">
        <el-input v-model="search" placeholder="搜索账号 / 姓名 / 备注" clearable class="search-input" @keyup.enter="page = 1; loadUsers()" @clear="page = 1; loadUsers()" />
        <div class="toolbar-right">
          <el-button plain @click="page = 1; loadUsers()">查询</el-button>
          <el-button type="primary" @click="openCreate">新增用户</el-button>
        </div>
      </div>

      <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" />

      <el-table v-loading="loading" :data="rows" size="small" border stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="username" label="用户名" width="160" />
        <el-table-column prop="real_name" label="姓名" width="140">
          <template #default="{ row }">{{ String(row.real_name ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column label="角色" min-width="200">
          <template #default="{ row }">
            <el-tag v-for="name in roleNames(row)" :key="name" size="small" effect="plain" class="role-tag">{{ name }}</el-tag>
            <span v-if="!roleNames(row).length" class="muted">未分配</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="Number(row.status) === 1 ? 'success' : 'info'" size="small">
              {{ Number(row.status) === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="last_login_time" label="最后登录" width="170">
          <template #default="{ row }">{{ String(row.last_login_time ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ String(row.remark ?? '').trim() || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              link
              type="danger"
              :disabled="Number(row.status) === 0 || row.id === auth.user?.id"
              @click="deactivate(row)"
            >
              停用
            </el-button>
          </template>
        </el-table-column>
        <template #empty>暂无用户</template>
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
          @current-change="loadUsers"
        />
      </div>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="560px" append-to-body>
      <el-alert v-if="saveError" :title="`保存失败：${saveError}`" type="error" show-icon :closable="false" class="dialog-error" />
      <el-form label-width="96px">
        <el-form-item label="用户名" required>
          <el-input v-model="form.username" :disabled="editingId !== null" maxlength="64" placeholder="2-64 位中文、字母、数字、下划线、点或短横线" />
        </el-form-item>
        <el-form-item :label="editingId === null ? '密码' : '重置密码'" :required="editingId === null">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            maxlength="64"
            :placeholder="editingId === null ? '至少 6 位' : '留空则不修改'"
          />
        </el-form-item>
        <el-form-item label="姓名">
          <el-input v-model="form.real_name" maxlength="64" />
        </el-form-item>
        <el-form-item label="角色" required>
          <el-select v-model="form.role_ids" multiple placeholder="请选择角色" class="full">
            <el-option v-for="role in roles" :key="role.id" :label="role.role_name" :value="role.id" />
          </el-select>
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
        <el-button :disabled="saving" @click="dialogVisible = false">取消</el-button>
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

.role-tag {
  margin-right: 6px;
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

.dialog-error {
  margin-bottom: 10px;
}

.full {
  width: 100%;
}
</style>