import { request } from './http'
import type { AdPushImportResult, AdPushPage } from '@/types/business'

export interface AdPushQuery {
  page: number
  page_size: number
  search?: string
  stat_date?: string
  country?: string
}

export const fetchAdPushList = (params: AdPushQuery) =>
  request<AdPushPage>({ url: '/api/ad-product-push', method: 'get', params })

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
