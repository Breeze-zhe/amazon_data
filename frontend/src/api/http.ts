import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult } from '@/types/api'

const http = axios.create({
  // 开发环境走 vite proxy（见 vite.config.ts）；生产环境可用 VITE_API_BASE 指向网关地址
  baseURL: import.meta.env.VITE_API_BASE ?? '',
  timeout: 15000,
})

/**
 * 统一请求出口：拆掉 Result 外壳，业务失败统一弹提示并抛出。
 */
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  try {
    const response = await http.request<ApiResult<T>>(config)
    const body = response.data
    if (body.code !== 0) {
      ElMessage.error(body.message || '请求失败')
      throw new Error(body.message || '请求失败')
    }
    return body.data as T
  } catch (error) {
    if (axios.isAxiosError(error)) {
      const message = error.response ? `请求失败（${error.response.status}）` : '网络异常，请检查后端是否已启动'
      ElMessage.error(message)
      throw new Error(message)
    }
    throw error
  }
}

export default http
