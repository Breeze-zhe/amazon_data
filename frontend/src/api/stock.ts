import { request } from './http'
import type { ImportStats, StockHistory, StockPage } from '@/types/business'

export interface StockQuery {
  page: number
  page_size: number
  search?: string
  metric?: string
}

export interface StockImportResult {
  stats: ImportStats
  missing_headers: string[]
  import_date: string
  message: string
}

export const fetchStockData = (params: StockQuery) =>
  request<StockPage>({ url: '/api/stock-data', method: 'get', params })

export const fetchStockHistory = (sellerSku: string) =>
  request<StockHistory>({ url: '/api/stock-data/history', method: 'get', params: { seller_sku: sellerSku } })

export const importStockExcel = (file: File) => {
  const form = new FormData()
  form.append('file', file)
  return request<StockImportResult>({
    url: '/api/stock-data/import',
    method: 'post',
    data: form,
    timeout: 120000,
  })
}