import { request } from './http'
import type {
  OrderFilters,
  OrderHistory,
  OrderImportStats,
  OrderOverview,
  OrderPage,
  OrderPareto,
  WeekRatioSummary,
  WeekRatioTable,
} from '@/types/business'

export interface OrderQuery {
  page: number
  page_size: number
  operation?: string
  asin?: string
  country_name?: string
}

export const fetchOrderData = (params: OrderQuery) =>
  request<OrderPage>({ url: '/api/order-data', method: 'get', params })

export const fetchOrderFilters = () =>
  request<OrderFilters>({ url: '/api/order-data/filters', method: 'get' })

export const fetchOrderHistory = (params: { asin_country: string; start_date?: string; end_date?: string }) =>
  request<OrderHistory>({ url: '/api/order-data/history', method: 'get', params })

/** 数据概览：昨日订单量 + 近 30 天每日订单量 */
export const fetchOrderOverview = () =>
  request<OrderOverview>({ url: '/api/order-data/overview', method: 'get' })

/** 数据概览 · 产品帕累托：区间内各产品销售额降序 + 累计占比 */
export const fetchOrderPareto = (params: { start_date?: string; end_date?: string }) =>
  request<OrderPareto>({ url: '/api/order-data/pareto', method: 'get', params })

/** 数据概览 · 周度环比：最近 4 周销量与 4 张实时环比卡片 */
export const fetchWeekRatioSummary = () =>
  request<WeekRatioSummary>({ url: '/api/order-data/week-ratio/summary', method: 'get' })

/** 数据概览 · 周度环比：增长/下降前十（读结果表） */
export const fetchWeekRatioProducts = (direction: 'growth' | 'decline') =>
  request<WeekRatioTable>({ url: '/api/order-data/week-ratio/products', method: 'get', params: { direction } })

export const importOrderExcel = (file: File) => {
  const form = new FormData()
  form.append('file', file)
  return request<{ stats: OrderImportStats }>({
    url: '/api/order-data/import',
    method: 'post',
    data: form,
    timeout: 180000,
  })
}