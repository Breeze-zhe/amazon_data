import { request } from './http'
import type { ImportStats, ShipmentPage } from '@/types/business'

export interface ShipmentQuery {
  page: number
  page_size: number
  search?: string
  status?: string
}

export interface ShipmentImportResult {
  stats: ImportStats
  missing_headers: string[]
  message: string
}

export const fetchShipmentOrders = (params: ShipmentQuery) =>
  request<ShipmentPage>({ url: '/api/shipment-orders', method: 'get', params })

export const importShipmentExcel = (file: File) => {
  const form = new FormData()
  form.append('file', file)
  return request<ShipmentImportResult>({
    url: '/api/shipment-orders/import',
    method: 'post',
    data: form,
    timeout: 180000,
  })
}
