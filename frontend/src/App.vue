<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

interface MenuItem {
  index: string
  label: string
  icon?: string
  permission?: string
}

interface MenuGroup {
  index: string
  label: string
  icon: string
  children: MenuItem[]
}

const isLoginPage = computed(() => route.path === '/login')

const baseItems: MenuItem[] = [
  { index: '/overview', label: '数据概览', icon: '▦' },
  { index: '/basic-info', label: '基本信息', icon: 'B' },
  { index: '/todo-list', label: '待办事项', icon: '✓' },
  { index: '/order-data', label: '订单列表', icon: 'O' },
]

/** 二级菜单：日跟进 */
const followGroups: MenuGroup[] = [
  {
    index: 'day-follow',
    label: '日跟进',
    icon: 'D',
    children: [
      { index: '/day-data', label: '日数据跟进' },
      { index: '/product-operation-logs', label: '商品操作日志' },
    ],
  },
]

/** 二级菜单：备货发运 */
const stockGroups: MenuGroup[] = [
  {
    index: 'stock-shipping',
    label: '备货发运',
    icon: '▩',
    children: [
      { index: '/stock-board', label: '备货看板' },
      { index: '/shipment-orders', label: '发运单信息' },
    ],
  },
]

/** 二级菜单：库存管理 */
const inventoryGroups: MenuGroup[] = [
  {
    index: 'inventory-manage',
    label: '库存管理',
    icon: 'I',
    children: [
      { index: '/inventory-overview', label: '基础概览' },
      { index: '/inventory-list', label: '库存列表' },
      { index: '/inventory-analysis', label: '库存分析' },
    ],
  },
]

/** 二级菜单：广告活动 */
const adGroups: MenuGroup[] = [
  {
    index: 'ad-activity',
    label: '广告活动',
    icon: 'A',
    children: [
      { index: '/ad-monitor', label: '广告监控' },
      { index: '/ad-alerts', label: '广告提醒' },
    ],
  },
]

const menuGroups: MenuGroup[] = [...followGroups, ...stockGroups, ...inventoryGroups, ...adGroups]

const settingItems: MenuItem[] = [
  { index: '/settings/tag-groups', label: '标签组', permission: 'settings:write' },
  { index: '/settings/tags', label: '标签', permission: 'tag:write' },
  { index: '/users', label: '用户管理', permission: 'user:manage' },
  { index: '/operation-logs', label: '操作日志' },
]

const visibleSettingItems = computed(() =>
  settingItems.filter((item) => !item.permission || auth.can(item.permission)),
)

const activeMenu = computed(() => route.path)

const settingsOpen = computed(() =>
  route.path.startsWith('/settings') || route.path === '/users' || route.path === '/operation-logs',
)

/** 当前路由落在哪些二级菜单内，用于自动展开 */
const openedGroups = computed(() => {
  const opened: string[] = []
  for (const group of menuGroups) {
    if (group.children.some((child) => route.path === child.index || route.path.startsWith(`${child.index}/`))) {
      opened.push(group.index)
    }
  }
  if (settingsOpen.value) opened.push('settings')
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
        <el-menu-item v-for="item in baseItems" :key="item.index" :index="item.index">
          <span class="menu-icon">{{ item.icon }}</span>
          <span>{{ item.label }}</span>
        </el-menu-item>
        <el-sub-menu v-for="group in menuGroups" :key="group.index" :index="group.index">
          <template #title>
            <span class="menu-icon">{{ group.icon }}</span>
            <span>{{ group.label }}</span>
          </template>
          <el-menu-item v-for="child in group.children" :key="child.index" :index="child.index">
            <span>{{ child.label }}</span>
          </el-menu-item>
        </el-sub-menu>
        <el-sub-menu v-if="visibleSettingItems.length" index="settings">
          <template #title>
            <span class="menu-icon">⚙</span>
            <span>基础设置</span>
          </template>
          <el-menu-item v-for="item in visibleSettingItems" :key="item.index" :index="item.index">
            <span>{{ item.label }}</span>
          </el-menu-item>
        </el-sub-menu>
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