import { request } from './http'
import type {
  AdGroupPage,
  AdMonitorDashboard,
  AdMonitorMeta,
  AdPushImportResult,
  AdPushPage,
} from '@/types/business'

export interface AdPushQuery {
  page: number
  page_size: number
  search?: string
  stat_date?: string
  country?: string
}

export const fetchAdPushList = (params: AdPushQuery) =>
  request<AdPushPage>({ url: '/api/ad-product-push', method: 'get', params })

export interface AdMonitorQuery {
  mode: 'week' | 'month'
  start?: string
  end?: string
  currency?: string
  portfolio?: string
  search?: string
  page: number
  page_size: number
}

export const fetchAdMonitorMeta = (currency?: string) =>
  request<AdMonitorMeta>({
    url: '/api/ad-product-push/meta',
    method: 'get',
    params: currency ? { currency } : {},
  })

export const fetchAdMonitorDashboard = (params: AdMonitorQuery) =>
  request<AdMonitorDashboard>({ url: '/api/ad-product-push/dashboard', method: 'get', params })

export interface AdGroupQuery {
  asin: string
  country: string
  site?: string
  start?: string
  end?: string
  currency?: string
  portfolio?: string
  page: number
  page_size: number
}

export const fetchAdGroupDetail = (params: AdGroupQuery) =>
  request<AdGroupPage>({ url: '/api/ad-product-push/ad-groups', method: 'get', params })

/** 上传文件夹内的全部推广表（xlsx/xls），后端按文件名日期 + 账号 + 广告组聚合入库 */
export const importAdPushFolder = (files: File[]) => {
  const form = new FormData()
  files.forEach((file) => form.append('files', file, file.name))
  return request<AdPushImportResult>({
    url: '/api/ad-product-push/import',
    method: 'post',
    data: form,
    timeout: 300000,
  })
}
