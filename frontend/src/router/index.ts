import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/overview' },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { title: '登录', public: true },
    },
    {
      path: '/overview',
      name: 'overview',
      component: () => import('@/views/OverviewView.vue'),
      meta: { title: '数据概览' },
    },
    {
      path: '/basic-info',
      name: 'basic-info',
      component: () => import('@/views/BasicInfoView.vue'),
      meta: { title: '基本信息' },
    },
    {
      path: '/todo-list',
      name: 'todo-list',
      component: () => import('@/views/TodoListView.vue'),
      meta: { title: '待办事项' },
    },
    {
      path: '/day-data',
      name: 'day-data',
      component: () => import('@/views/DayDataView.vue'),
      meta: { title: '日数据跟进' },
    },
    {
      path: '/stock-data',
      name: 'stock-data',
      component: () => import('@/views/StockDataView.vue'),
      meta: { title: '库存跟进' },
    },
    {
      path: '/stock-board',
      name: 'stock-board',
      component: () => import('@/views/StockBoardView.vue'),
      meta: { title: '备货看板' },
    },
    {
      path: '/shipment-orders',
      name: 'shipment-orders',
      component: () => import('@/views/ShipmentOrderView.vue'),
      meta: { title: '发运单信息' },
    },
    {
      path: '/order-data',
      name: 'order-data',
      component: () => import('@/views/OrderDataView.vue'),
      meta: { title: '订单列表' },
    },
    {
      path: '/product-operation-logs',
      name: 'product-operation-logs',
      component: () => import('@/views/ProductOperationLogView.vue'),
      meta: { title: '商品操作日志' },
    },
    {
      path: '/inventory-list',
      name: 'inventory-list',
      component: () => import('@/views/InventoryListView.vue'),
      meta: { title: '库存列表' },
    },
    {
      path: '/inventory-analysis',
      name: 'inventory-analysis',
      component: () => import('@/views/InventoryAnalysisView.vue'),
      meta: { title: '库存分析' },
    },
    {
      path: '/ad-monitor',
      name: 'ad-monitor',
      component: () => import('@/views/AdMonitorView.vue'),
      meta: { title: '广告监控' },
    },
    {
      path: '/ad-alerts',
      name: 'ad-alerts',
      component: () => import('@/views/PlaceholderView.vue'),
      meta: { title: '广告提醒' },
    },
    {
      path: '/ad-activity',
      redirect: '/ad-monitor',
    },
    {
      path: '/operation-logs',
      name: 'operation-logs',
      component: () => import('@/views/PlaceholderView.vue'),
      meta: { title: '操作日志' },
    },
    {
      path: '/settings/tag-groups',
      name: 'tag-groups',
      component: () => import('@/views/TagGroupsView.vue'),
      meta: { title: '标签组', permission: 'settings:write' },
    },
    {
      path: '/settings/tags',
      name: 'tags',
      component: () => import('@/views/TagsView.vue'),
      meta: { title: '标签', permission: 'tag:write' },
    },
    {
      path: '/users',
      name: 'users',
      component: () => import('@/views/UserManagementView.vue'),
      meta: { title: '用户管理', permission: 'user:manage' },
    },
    {
      path: '/products',
      name: 'products',
      component: () => import('@/views/ProductListView.vue'),
      meta: { title: '商品列表（示例模块）' },
    },
  ],
})

/** 当前账号已分配菜单对应的可访问路由 */
function allowedMenuPaths(auth: ReturnType<typeof useAuthStore>): string[] {
  const paths: string[] = []
  for (const node of auth.menus ?? []) {
    if (node.children?.length) {
      for (const child of node.children) {
        if (child.path) paths.push(child.path)
      }
    } else if (node.path) {
      paths.push(node.path)
    }
  }
  return paths
}

function firstMenuPath(auth: ReturnType<typeof useAuthStore>): string {
  return allowedMenuPaths(auth)[0] || '/overview'
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (to.meta.public) {
    if (to.path === '/login' && auth.isLoggedIn) {
      return firstMenuPath(auth)
    }
    return true
  }

  if (!auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (!auth.user || !auth.user.menus) {
    try {
      await auth.refresh()
    } catch {
      auth.reset()
      return { path: '/login', query: { redirect: to.fullPath } }
    }
  }

  const allowed = allowedMenuPaths(auth)
  const permission = to.meta.permission as string | undefined
  if (permission && !auth.can(permission)) {
    ElMessage.warning('当前账号没有访问该页面的权限')
    return allowed[0] || '/overview'
  }

  // 菜单权限：左侧菜单与可访问路由由 sys_menu + sys_user_menu 决定
  if (allowed.length) {
    if (!allowed.includes(to.path)) {
      if (to.path !== '/' && to.path !== '/overview') {
        ElMessage.warning('当前账号没有访问该页面的菜单权限')
      }
      return allowed[0]
    }
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · Amazon Data` : 'Amazon Data'
})

export default router