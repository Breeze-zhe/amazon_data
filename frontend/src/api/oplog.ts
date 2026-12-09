import { request } from './http'
import type { OperationLogPage, OperationOptions, Row } from '@/types/business'

export const fetchOperationLogs = (params: {
  page: number
  page_size: number
  search?: string
  tag_id?: number | string
}) => request<OperationLogPage>({ url: '/api/product-operation-logs', method: 'get', params })

export const fetchOperationOptions = () =>
  request<OperationOptions>({ url: '/api/product-operation-logs/options', method: 'get' })

export interface OperationLogForm {
  asin_country: string
  tag_id: number | string
  remark: string
  operate_date: string
}

export const createOperationLog = (data: OperationLogForm) =>
  request<{ id: number }>({ url: '/api/product-operation-logs', method: 'post', data })

export const updateOperationLog = (id: number | string, data: OperationLogForm) =>
  request<void>({ url: `/api/product-operation-logs/${id}`, method: 'patch', data })

export interface OperationLogRow extends Row {}