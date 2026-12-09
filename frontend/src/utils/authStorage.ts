import type { UserProfile } from '@/types/auth'

const STORAGE_KEY = 'amazon-data-auth'

export interface StoredAuth {
  token: string
  user: UserProfile | null
  expiresAt: number
}

export function readAuth(): StoredAuth | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as StoredAuth
    if (!parsed || typeof parsed.token !== 'string') return null
    return parsed
  } catch {
    return null
  }
}

export function writeAuth(value: StoredAuth) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(value))
}

export function clearAuth() {
  localStorage.removeItem(STORAGE_KEY)
}

/** 登录态失效：清理本地令牌并回到登录页（整页跳转，避免与路由初始化互相依赖）。 */
export function redirectToLogin() {
  clearAuth()
  const current = window.location.pathname + window.location.search
  if (current.startsWith('/login')) return
  window.location.assign(`/login?redirect=${encodeURIComponent(current)}`)
}