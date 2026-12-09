import { request } from './http'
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