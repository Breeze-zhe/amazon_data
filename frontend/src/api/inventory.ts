import { request } from './http'
import type { InventoryPage } from '@/types/business'

export interface InventoryQuery {
  page: number
  page_size: number
  search?: string
  import_date?: string
  site_code?: string
}

export interface InventoryImportResult {
  stats: Record<string, number | string>
  missing_headers: string[]
  message: string
}

export const fetchInventoryRows = (params: InventoryQuery) =>
  request<InventoryPage>({ url: '/api/inventory-data', method: 'get', params })

export const importInventoryFiles = (files: File[]) => {
  const form = new FormData()
  files.forEach((file) => form.append('files', file))
  return request<InventoryImportResult>({
    url: '/api/inventory-data/import',
    method: 'post',
    data: form,
    timeout: 180000,
  })
}
