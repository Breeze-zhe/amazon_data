import { defineStore } from 'pinia'
import type { UserProfile } from '@/types/auth'
import { fetchMe, login as loginApi, logout as logoutApi } from '@/api/auth'
import { clearAuth, readAuth, writeAuth } from '@/utils/authStorage'

interface AuthState {
  token: string
  user: UserProfile | null
  expiresAt: number
}

/**
 * 登录状态：令牌与用户信息持久化在 localStorage，
 * 权限判断统一走 can()，与后端 @RequirePermission 的权限点保持一致。
 */
export const useAuthStore = defineStore('auth', {
  state: (): AuthState => {
    const stored = readAuth()
    return {
      token: stored?.token ?? '',
      user: stored?.user ?? null,
      expiresAt: stored?.expiresAt ?? 0,
    }
  },
  getters: {
    isLoggedIn: (state) => Boolean(state.token),
    permissionSet: (state) => new Set(state.user?.permissions ?? []),
    displayName: (state) => state.user?.real_name || state.user?.username || '',
    roleNames: (state) => state.user?.roles ?? [],
    dataScopeRestricted: (state) => Boolean(state.user?.data_scope?.restricted),
    dataScopeOperation: (state) => state.user?.data_scope?.operation ?? '',
    menus: (state) => state.user?.menus ?? [],
  },
  actions: {
    can(permission: string) {
      return this.permissionSet.has(permission)
    },
    persist() {
      writeAuth({ token: this.token, user: this.user, expiresAt: this.expiresAt })
    },
    async login(username: string, password: string) {
      const session = await loginApi(username, password)
      this.token = session.token
      this.user = session.user
      this.expiresAt = session.expires_at
      this.persist()
      return session.user
    },
    async refresh() {
      this.user = await fetchMe()
      this.persist()
      return this.user
    },
    async logout() {
      try {
        await logoutApi()
      } catch {
        // 令牌失效也视为已退出，忽略异常
      }
      this.reset()
    },
    reset() {
      this.token = ''
      this.user = null
      this.expiresAt = 0
      clearAuth()
    },
  },
})