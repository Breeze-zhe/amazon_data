import { request } from './http'
import type { InventoryAnalysis, InventoryForecast, InventoryKpi, InventoryPage } from '@/types/business'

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
  /** 测试货件 JSON（仅本次弹窗会话内生效，不落库） */
  tests?: string
}

export const fetchInventoryForecast = (params: InventoryForecastQuery) =>
  request<InventoryForecast>({ url: '/api/inventory-data/analysis/forecast', method: 'get', params })

/** 库存基础概览 · 运营维度核心库存 KPI（operation 为空表示全部，数据权限由后端按登录用户过滤） */
export const fetchInventoryKpiByOperation = (operation = '') =>
  request<InventoryKpi>({
    url: '/api/inventory-data/kpi/by-operation',
    method: 'get',
    params: { operation },
  })

/** 库存基础概览 · 区域维度核心库存 KPI（operation 为运营筛选，空表示全部） */
export const fetchInventoryKpiByRegion = (operation = '') =>
  request<InventoryKpi>({
    url: '/api/inventory-data/kpi/by-region',
    method: 'get',
    params: { operation },
  })
