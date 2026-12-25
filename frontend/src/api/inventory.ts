import { request } from './http'
import type { InventoryAnalysis, InventoryForecast, InventoryPage } from '@/types/business'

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

export interface InventoryAnalysisQuery {
  category?: string
  search?: string
  ignored?: boolean
}

export const fetchInventoryAnalysis = (params: InventoryAnalysisQuery) =>
  request<InventoryAnalysis>({ url: '/api/inventory-data/analysis', method: 'get', params })

export const setInventoryIgnore = (sellerSkuSite: string, ignored: boolean) =>
  request<boolean>({
    url: '/api/inventory-data/analysis/ignore',
    method: 'post',
    data: { seller_sku_site: sellerSkuSite, ignored },
  })

export interface InventoryForecastQuery {
  seller_sku_site: string
  monthly_sales?: number
  days?: number
}

export const fetchInventoryForecast = (params: InventoryForecastQuery) =>
  request<InventoryForecast>({ url: '/api/inventory-data/analysis/forecast', method: 'get', params })
