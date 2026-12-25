/** 库存基础概览 · 核心库存 KPI 客户端缓存（首次查询后缓存，库存导入后清空） */

const cache = new Map<string, unknown>()
const MAX_ENTRIES = 16

export function inventoryKpiCacheKey(kind: 'by-operation' | 'by-region', operation: string): string {
  return `inventory-kpi:${kind}:${operation || ''}`
}

export function getInventoryKpiCache<T>(key: string): T | null {
  const value = cache.get(key)
  return value === undefined ? null : (value as T)
}

export function setInventoryKpiCache<T>(key: string, value: T): void {
  if (cache.size >= MAX_ENTRIES && !cache.has(key)) {
    cache.clear()
  }
  cache.set(key, value)
}

export function clearInventoryKpiCache(): void {
  cache.clear()
}
