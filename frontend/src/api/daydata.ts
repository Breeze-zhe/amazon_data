import { request } from './http'
import type { Row } from '@/types/business'

export interface DayTag {
  key: string
  label: string
  color: string
  group: string
}

export interface DayDeal {
  type: string
  label: string
}

export interface DayRow extends Row {
  id: string
  data_id: string
  name: string
  operation: string
  asin: string
  asin_country: string
  country: string
  country_name: string
  link: string
  picture: string
  buy_box: string
  price: string
  deal: DayDeal[]
  star: string
  reviews: string
  bsr: string
  follow_sale: string
  inventory: string
  count_day: string
  tags: DayTag[]
  tag_keys: string[]
  metric_flags: Record<string, boolean>
}

export interface DayDataPage {
  rows: DayRow[]
  summary: Record<string, number>
  metric: string
  tag_definitions: Record<string, { label: string; color: string; group: string }>
  total: number
  page: number
  page_size: number
  total_pages: number
  date: string
  latest_date: string
}

export interface DayTrendPoint {
  count_day: string
  price: string
  price_value: number | null
  bsr: string
  bsr_value: number | null
  reviews: string
  reviews_value: number | null
  star: string
  star_value: number | null
}

export interface DayTrend {
  data_id: number
  start_date: string
  end_date: string
  points: DayTrendPoint[]
}

export interface DayQuery {
  page: number
  page_size: number
  search?: string
  operation?: string
  date?: string
  metric?: string
}

export const fetchDayData = (params: DayQuery) =>
  request<DayDataPage>({ url: '/api/day-data', method: 'get', params })

export const fetchDayTrend = (params: { data_id: number | string; end_date?: string }) =>
  request<DayTrend>({ url: '/api/day-data/trend', method: 'get', params })