/** 数据概览 · 周度环比：客户端缓存（首次查询后缓存，订单导入后清空） */

const cache = new Map<string, unknown>()
const MAX_ENTRIES = 12

export function weekRatioCacheKey(part: string): string {
  return `week-ratio:${part}`
}

export function getWeekRatioCache<T>(key: string): T | null {
  const value = cache.get(key)
  return value === undefined ? null : (value as T)
}

export function setWeekRatioCache<T>(key: string, value: T): void {
  if (cache.size >= MAX_ENTRIES && !cache.has(key)) {
    cache.clear()
  }
  cache.set(key, value)
}

export function clearWeekRatioCache(): void {
  cache.clear()
}
