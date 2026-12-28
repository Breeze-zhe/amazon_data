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

/** 备货看板：每周单元格里的指标 */
export interface StockWeekCell {
  pendingOrder: number | null
  availableInventory: number | null
  inTransit: number | null
  adjustmentAmount: number | null
  overdueReassignment: number | null
  stockQuantity: number | null
  otherQuantity: number | null
  seaQuantity: number | null
  stockingMethod: string | null
  supportDays: number | null
  sellableDays: number | null
  weightedSales: number | null
  predictedDailySales: number | null
  predictedSupportDays: number | null
  stockStatus: string | null
  statusDays: number | null
}

/** 备货看板：一个 SKU 一行，weekly 按周标签取格子 */
export interface StockMatrixRow {
  sellerSku: string
  asin: string | null
  fnsku: string | null
  productName: string | null
  site: string | null
  groupName: string | null
  accountName: string | null
  account: string | null
  salesperson: string | null
  erpSku: string | null
  productType: string | null
  siteCategory: string | null
  mark: string | null
  productAttr: string | null
  fbaSizeCatalog: string | null
  capacityLevel: string | null
  firstLegMethod: string | null
  grossWeight: number | null
  dimensions: string | null
  boxQuantity: number | null
  minOrderQuantity: number | null
  supplyStatus: string | null
  peakMonths: string | null
  stockStatus: string | null
  stockDate: string | null
  weekly: Record<string, StockWeekCell>
}

export interface StockWeekMeta {
  weekLabel: string
  stockDate: string | null
}

export interface StockMatrixSummary {
  skuCount: number
  pendingCount: number
  inTransitCount: number
  adjustmentCount: number
  overdueCount: number
  stockCount: number
}

export interface StockMatrix {
  week_labels: string[]
  weeks: StockWeekMeta[]
  summary: StockMatrixSummary
  rows: StockMatrixRow[]
  total: number
  page: number
  page_size: number
  total_pages: number
}

/** 发运单信息 */
export interface ShipmentOrderRow {
  id: number
  productName: string
  sellerSku: string | null
  site: string | null
  accountId: string | null
  shipmentNo: string | null
  shipmentBatchNo: string | null
  platformOrderNo: string | null
  platformOrderStatus: string | null
  logisticsType: string | null
  logisticsMethod: string | null
  shippingWarehouse: string | null
  arrivalWarehouse: string | null
  arrivalWarehouseName: string | null
  trackingNo: string | null
  quantity: number | null
  shipmentStatus: string | null
  shipmentDate: string | null
  arrivalDate: string | null
  inTransitDays: number | null
  listingTime: string | null
  sourceCreateTime: string | null
  sourceUpdateTime: string | null
}

export interface ShipmentSummary {
  totalCount: number
  shipmentCount: number
  totalQuantity: number
  arrivedCount: number
  voidCount: number
  inTransitCount: number
}

export interface ShipmentPage {
  rows: ShipmentOrderRow[]
  summary: ShipmentSummary
  filters: {
    statuses: string[]
  }
  total: number
  page: number
  page_size: number
  total_pages: number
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

export interface OrderOverviewPoint {
  date: string
  orders: number
  sales: number
}

export interface OrderOverview {
  yesterday: string
  yesterday_orders: number
  yesterday_sales: number
  latest_day: string | null
  start_date: string
  end_date: string
  total_orders: number
  points: OrderOverviewPoint[]
  this_week_sales: number
  last_week_sales: number
  last_month_sales: number
  this_month_sales: number
  this_week_range: string
  last_week_range: string
  last_month_range: string
  this_month_range: string
}

/** 数据概览 · 产品帕累托 */
export interface OrderParetoItem {
  product: string
  sales: number
  orders: number
  /** 单项占比（%） */
  share: number
  /** 累计占比（%） */
  cumulative: number
}

export interface OrderPareto {
  start: string
  end: string
  total_sales: number
  total_orders: number
  product_count: number
  items: OrderParetoItem[]
}

export interface OrderImportStats {
  input_rows: number
  inserted_rows: number
  replaced_rows: number
  /** 因无法匹配而跳过不导入的总条数 */
  skipped_rows: number
  /** 其中账号末位字母无法匹配国家且文件国家列为空的行数 */
  skipped_country_rows: number
  /** 其中 ASIN + 国家在基本信息表匹配不到的条数 */
  unmatched_rows: number
  scope_count: number
  date_start: string
  date_end: string
}

/** 数据概览 · 周度环比：顶部卡片 */
export interface WeekRatioCard {
  key: string
  title: string
  value: number
  /** 统计周标签，如 2026W52 */
  week_label: string
  /** 对比周标签，如 2026W51 */
  prev_week_label: string
  hint: string
}

export interface WeekRatioWeek {
  label: string
  start: string
  end: string
  qty: number
}

export interface WeekRatioSummary {
  today: string
  weeks: WeekRatioWeek[]
  cards: WeekRatioCard[]
}

/** 数据概览 · 周度环比：增长/下降前十行 */
export interface WeekRatioItem {
  rank_no?: number
  product_name: string
  link?: string | null
  operation?: string | null
  cur_qty: number
  prev_qty: number
  prev2_qty: number
  prev3_qty: number
  diff_qty: number
  week_label?: string
  prev_week_label?: string
  prev2_week_label?: string
  prev3_week_label?: string
  stat_date?: string | null
}

export interface WeekRatioTable {
  week_label: string
  prev_week_label: string
  prev2_week_label: string
  prev3_week_label: string
  direction: 'growth' | 'decline'
  stat_date?: string | null
  items: WeekRatioItem[]
}

/** 库存基础概览 · 核心库存 KPI 行 */
export interface InventoryKpiRow {
  name: string
  qty90: number
  amount90: number
  /** 库龄90+金额占比（%） */
  ratio90: number
  redundant_qty: number
  redundant_amount: number
  /** 冗余金额占比（%） */
  redundant_ratio: number
  in_stock_amount: number
}

export interface InventoryKpi {
  import_date: string
  operation: string
  rows: InventoryKpiRow[]
  total: InventoryKpiRow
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
export interface AdPushRow {
  id: number | string
  statDate: string
  accountShort: string
  currency: string
  campaignName: string
  adGroupName: string
  country: string
  adSku: string
  adAsin: string
  impressions: number
  clicks: number
  cpc: number | null
  spend: number
  sales7d: number
  units7d: number
  acos: number | null
  cvr: number | null
  ctr: number | null
  tacos: number | null
  sourceFile: string
}

export interface AdPushSummary {
  groupCount: number
  impressions: number
  clicks: number
  spend: number
  sales7d: number
  units7d: number
  cpc: number
}

export interface AdPushPage {
  rows: AdPushRow[]
  summary: AdPushSummary
  filters: {
    dates: string[]
    countries: string[]
  }
  total: number
  page: number
  page_size: number
  total_pages: number
}

export interface AdPushImportResult {
  stats: {
    total_files: number
    parsed_files: number
    skipped_files: number
    rows_read: number
    deleted_rows: number
    saved_rows: number
  }
  errors: string[]
  message: string
}

export interface AdMonitorMeta {
  min_period: string
  max_period: string
  currencies: string[]
  portfolios: string[]
  default_currency: string
}

export interface AdMonitorSummary {
  productCount: number
  impressions: number
  clicks: number
  spend: number
  sales7d: number
  units7d: number
}

export interface AdMonitorTrendPoint {
  period: string
  impressions: number
  clicks: number
  spend: number
  sales7d: number
  units7d: number
}

export interface AdMonitorProductRow {
  asin: string
  country: string
  /** 站点账号（基本信息表 amazon_data.site，与推广表 account_short 一致） */
  site: string
  productName: string
  sellerSku: string
  currency: string
  impressions: number
  clicks: number
  spend: number
  sales7d: number
  units7d: number
}

export interface AdMonitorDashboard {
  summary: AdMonitorSummary
  trend: AdMonitorTrendPoint[]
  rows: AdMonitorProductRow[]
  total: number
  page: number
  page_size: number
  total_pages: number
}

export interface AdGroupRow {
  portfolioName: string
  campaignName: string
  adGroupName: string
  currency: string
  impressions: number
  clicks: number
  spend: number
  sales7d: number
  units7d: number
}

export interface AdGroupPage {
  rows: AdGroupRow[]
  total: number
  page: number
  page_size: number
  total_pages: number
}

/** 库存列表（重点listing报告-导出销售作业Listing列表） */
export interface InventoryRow {
  id: number
  importDate: string
  sellerSkuSite: string
  siteCode: string | null
  site: string | null
  groupName: string | null
  sellerSku: string | null
  sku: string | null
  asin: string | null
  channel: string | null
  listingStatus: string | null
  sales3d: number | null
  sales7d: number | null
  sales15d: number | null
  sales30d: number | null
  sales60d: number | null
  sales90d: number | null
  salesAmount3d: number | null
  salesAmount7d: number | null
  salesAmount15d: number | null
  salesAmount30d: number | null
  salesAmount60d: number | null
  salesAmount90d: number | null
  buyerVisits: number | null
  salesStatus: string | null
  age0To90: number | null
  age91To180: number | null
  age181To270: number | null
  age271To365: number | null
  age365PlusNonUsEu: number | null
  age366To455UsEu: number | null
  age456PlusUsEu: number | null
  totalInventory: number | null
  inStock: number | null
  available: number | null
  unsellable: number | null
  reserved: number | null
  inTransit: number | null
  pendingOrder: number | null
  purchaseCost: number | null
}

export interface InventorySummary {
  totalCount: number
  skuCount: number
  totalInventory: number
  inStock: number
  available: number
  unsellable: number
  reserved: number
  inTransit: number
  pendingOrder: number
}

export interface InventoryPage {
  rows: InventoryRow[]
  summary: InventorySummary
  filters: {
    dates: string[]
    siteCodes: string[]
  }
  total: number
  page: number
  page_size: number
  total_pages: number
}

/** 库存分析（断货预测） */
export interface InventoryAnalysisRow {
  sellerSkuSite: string
  productName: string
  sellerSku: string
  sku: string
  asin: string
  siteCode: string
  site: string
  groupName: string
  channel: string
  listingStatus: string
  inStock: number
  inTransit: number
  dailySales: number
  inTransitDays: number | null
  ignored: boolean
  stockoutDate: string | null
  stockoutCountdown: number | null
  daysToLatest: number | null
  windowText: string
  safetyCap: number
  suggestShipQty: number
  shortageStart: string
  shortageDays: number | null
  avoidable: boolean | null
  urgency: string
  extraTag: string
  tags: string[]
}

export interface InventoryAnalysisCategory {
  key: string
  label: string
  count: number
}

export interface InventoryAnalysis {
  summary: {
    total_inventory: number
    sku_count: number
    sellable_inventory: number
    in_transit_inventory: number
  }
  categories: InventoryAnalysisCategory[]
  rows: InventoryAnalysisRow[]
  ignored_count: number
  today: string
  next_wednesday: string
  category: string
}

/** 库存预测（查看预测弹窗） */
export interface InventoryForecastSummary {
  sellerSkuSite: string
  productName: string
  sellerSku: string
  asin: string
  siteCode: string
  site: string
  inStock: number
  inTransitTotal: number
  sales30d: number
  monthlySalesUsed: number
  monthlySalesManual: boolean
  dailySales: number
  forecastDays: number
  stockoutDate: string
  shortageDays: number
  stockoutCountdown: number | null
}

export interface InventoryForecastBatch {
  name: string
  quantity: number
  shipDate: string
  transportMode: string
  transitDays: number | null
  arrivalDate: string
  depleteDate: string
  daysAfterArrival: number | null
  status: string
  source: string
  age90Date: string
  remainingAtAge90: number | null
  testIndex?: number | null
}

export interface InventoryForecastPoint {
  date: string
  total: number
  remaining: number[]
}

export interface InventoryForecastAlert {
  level: 'danger' | 'warning' | 'info' | 'success'
  text: string
}

export interface InventoryForecast {
  summary: InventoryForecastSummary
  transit_days: {
    sea: number | null | undefined
    air: number | null | undefined
    sea_lead?: number | null
    sea_first?: number | null
    sea_express?: number | null
    air_lead?: number | null
    air_first?: number | null
    air_express?: number | null
  }
  alerts: InventoryForecastAlert[]
  batches: InventoryForecastBatch[]
  series: InventoryForecastPoint[]
}
