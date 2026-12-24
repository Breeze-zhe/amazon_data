import { request } from './http'
import http from './http'
import { ElMessage } from 'element-plus'
import type { BasicInfoPage, Row, StatusTagGroups } from '@/types/business'

export interface BasicInfoQuery {
  page: number
  page_size: number
  search?: string
  operation?: string
  metric?: string
}

export interface RefreshResult {
  stats: Record<string, number>
  unmapped_headers: string[]
  message: string
}

/** 基本信息：分页、状态标签、运营选项、编辑、Excel 同步 */
export const fetchBasicInfo = (params: BasicInfoQuery) =>
  request<BasicInfoPage>({ url: '/api/basic-info', method: 'get', params })

export const fetchStatusTags = () =>
  request<StatusTagGroups>({ url: '/api/basic-info/status-tags', method: 'get' })

export const fetchOperations = () =>
  request<{ operations: string[] }>({ url: '/api/basic-info/operations', method: 'get' })

export const updateBasicInfo = (id: number | string, data: Record<string, unknown>) =>
  request<Row>({ url: `/api/basic-info/${id}`, method: 'patch', data })

export const refreshBasicInfo = () =>
  request<RefreshResult>({ url: '/api/basic-info/refresh', method: 'post', timeout: 120000 })

/** 上传 Excel 导入链接信息（相同 ASIN+国家 则更新，不淘汰文件外记录） */
export const importBasicExcel = (file: File) => {
  const form = new FormData()
  form.append('file', file)
  return request<RefreshResult>({
    url: '/api/basic-info/import',
    method: 'post',
    data: form,
    timeout: 180000,
  })
}

/** 下载导入模板：后端返回二进制，若拿到 JSON 说明是业务错误（未登录/无权限） */
export async function downloadTemplate() {
  const response = await http.get<Blob>('/api/basic-info/template', {
    responseType: 'blob',
    timeout: 60000,
  })
  const blob = response.data
  if (blob.type.includes('application/json')) {
    const text = await blob.text()
    let message = '模板下载失败'
    try {
      message = JSON.parse(text).message ?? message
    } catch {
      // 保持默认提示
    }
    ElMessage.error(message)
    throw new Error(message)
  }
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = '运营链接导入模板.xlsx'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}