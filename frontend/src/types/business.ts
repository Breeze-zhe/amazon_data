/** 业务数据类型：行数据均来自后端 Map，键名为数据库 snake_case 列名。 */
export type Row = Record<string, any>

export interface PagedPayload {
  rows: Row[]
  total: number
  page: number
  page_size: number
  total_pages: number
}

export interface BasicInfoPage extends PagedPayload {
  metric: string
  summary: Record<string, number>
}

export interface StockPage extends PagedPayload {
  metric: string
  date: string
  summary: Record<string, number>
}

export interface StockHistory {
  seller_sku: string
  rows: Row[]
  total: number
}

export interface TodoPage {
  rows: Row[]
  total: number
  metric: string
}

export interface SettingsPage extends PagedPayload {}

export interface TagItem {
  id: number | string
  tag_name: string
  color: string
  status: number
}

export interface StatusTagGroup {
  status: number
  tags: TagItem[]
}

export type StatusTagGroups = Record<string, StatusTagGroup>

export interface OrderPage extends PagedPayload {
  dates: string[]
  latest_day: string | null
}

export interface OrderDailyOperation {
  operation_type: string
  remark: string
}

export interface OrderHistoryPoint {
  date: string
  quantity: number
}

export interface OrderHistory {
  asin_country: string
  start_date: string | null
  end_date: string | null
  total_orders: number
  points: OrderHistoryPoint[]
}

export interface OrderFilters {
  operations: string[]
  sites: string[]
}

export interface OrderImportStats {
  input_rows: number
  inserted_rows: number
  replaced_rows: number
  unmatched_rows: number
  scope_count: number
  date_start: string
  date_end: string
}

export interface OperationLogPage extends PagedPayload {}

export interface OperationTypeOption {
  id: number
  tag_name: string
}

export interface OperationProductOption {
  asin_country: string
  asin: string
  name: string
  country_name: string
}

export interface OperationOptions {
  types: OperationTypeOption[]
  products: OperationProductOption[]
}

export interface ImportStats {
  total_rows?: number
  inserted_rows?: number
  skipped_missing_sku?: number
  skipped_unmatched_sku?: number
  skipped_empty_rows?: number
  [key: string]: number | undefined
}