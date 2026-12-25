<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import type { MenuNode } from '@/types/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const isLoginPage = computed(() => route.path === '/login')
/** 菜单完全由 sys_menu + sys_user_menu 驱动（登录后由 /api/auth/me 返回） */
const menus = computed<MenuNode[]>(() => auth.user?.menus ?? [])
const activeMenu = computed(() => route.path)

/** 当前路由落在哪些目录菜单内，用于自动展开 */
const openedGroups = computed(() => {
  const opened: string[] = []
  for (const node of menus.value) {
    if (node.children?.length
      && node.children.some((child) => route.path === child.path || route.path.startsWith(`${child.path}/`))) {
      opened.push(String(node.id))
    }
  }
  return opened
})

async function handleLogout() {
  await auth.logout()
  ElMessage.success('已退出登录')
  await router.replace('/login')
}
</script>

<template>
  <template v-if="isLoginPage">
    <RouterView />
  </template>
  <el-container v-else class="layout">
    <el-aside width="216px" class="aside">
      <div class="brand">
        <span class="brand-mark">AMZ</span>
        <span class="brand-text">Amazon Data</span>
      </div>
      <el-menu :default-active="activeMenu" router class="menu" :default-openeds="openedGroups">
        <template v-for="node in menus" :key="node.id">
          <el-sub-menu v-if="node.children && node.children.length" :index="String(node.id)">
            <template #title>
              <span class="menu-icon">{{ node.icon }}</span>
              <span>{{ node.label }}</span>
            </template>
            <el-menu-item v-for="child in node.children" :key="child.id" :index="child.path">
              <span>{{ child.label }}</span>
            </el-menu-item>
          </el-sub-menu>
          <el-menu-item v-else :index="node.path">
            <span class="menu-icon">{{ node.icon }}</span>
            <span>{{ node.label }}</span>
          </el-menu-item>
        </template>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header class="header">
        <span class="header-title">{{ route.meta.title ?? '工作台' }}</span>
        <div class="header-user">
          <el-tag v-if="auth.dataScopeRestricted" size="small" type="warning" effect="plain">
            数据范围：{{ auth.dataScopeOperation }}
          </el-tag>
          <span class="user-name">{{ auth.displayName }}</span>
          <el-tag v-for="role in auth.roleNames" :key="role" size="small" type="info" effect="plain">{{ role }}</el-tag>
          <el-button link type="primary" @click="handleLogout">退出登录</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <RouterView />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout {
  height: 100vh;
}

.aside {
  background: #1f2733;
  color: #e6edf3;
  display: flex;
  flex-direction: column;
}

.brand {
  height: 60px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 18px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 24px;
  border-radius: 5px;
  background: #2f6fed;
  color: #fff;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.4px;
}

.brand-text {
  font-size: 15px;
  font-weight: 600;
  color: #fff;
}

.menu {
  border-right: none;
  background: transparent;
  --el-menu-bg-color: transparent;
  --el-menu-text-color: #c3ccd8;
  --el-menu-hover-bg-color: rgba(255, 255, 255, 0.06);
  --el-menu-active-color: #fff;
}

.menu-icon {
  display: inline-flex;
  justify-content: center;
  width: 20px;
  margin-right: 8px;
  font-size: 13px;
  opacity: 0.85;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
}

.header-title {
  font-size: 15px;
  font-weight: 500;
  color: #303133;
}

.header-user {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: #606266;
}

.user-name {
  font-weight: 500;
  color: #303133;
}

.main {
  background: #f5f7fa;
  padding: 16px;
  overflow: auto;
}
</style>