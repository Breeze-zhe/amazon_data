import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult } from '@/types/api'
import { readAuth, redirectToLogin } from '@/utils/authStorage'

const http = axios.create({
  // 开发环境走 vite proxy（见 vite.config.ts）；生产环境可用 VITE_API_BASE 指向网关地址
  baseURL: import.meta.env.VITE_API_BASE ?? '',
  timeout: 15000,
})

http.interceptors.request.use((config) => {
  const auth = readAuth()
  if (auth?.token) {
    config.headers.Authorization = `Bearer ${auth.token}`
  }
  return config
})

/**
 * 统一请求出口：拆掉 Result 外壳，业务失败统一弹提示并抛出。
 * code=401 表示登录态失效，清理本地令牌并跳回登录页（登录接口本身除外）。
 */
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  let response
  try {
    response = await http.request<ApiResult<T>>(config)
  } catch (error) {
    if (axios.isAxiosError(error)) {
      const message = error.response ? `请求失败（${error.response.status}）` : '网络异常，请检查后端是否已启动'
      ElMessage.error(message)
      throw new Error(message)
    }
    throw error
  }

  const body = response.data
  if (body.code === 401) {
    if (config.url?.includes('/api/auth/login')) {
      ElMessage.error(body.message || '用户名或密码错误')
    } else {
      ElMessage.warning('登录已过期，请重新登录')
      redirectToLogin()
    }
    throw new Error(body.message || '请先登录')
  }
  if (body.code !== 0) {
    ElMessage.error(body.message || '请求失败')
    throw new Error(body.message || '请求失败')
  }
  return body.data as T
}

export default http