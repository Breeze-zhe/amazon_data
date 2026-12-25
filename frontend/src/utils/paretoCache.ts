import type { OrderPareto } from '@/types/business'

/**
 * 数据概览 · 产品帕累托的客户端缓存（按日期区间）。
 * 首次加载后缓存，切换日期时命中缓存即刻展示；订单导入（更新）成功后调用 clearParetoCache 清空，
 * 下次进入/刷新时重新请求并重新缓存。
 */
const cache = new Map<string, OrderPareto>()

export function paretoCacheKey(start: string, end: string): string {
  return `${start}|${end}`
}

export function getParetoCache(key: string): OrderPareto | undefined {
  return cache.get(key)
}

export function setParetoCache(key: string, value: OrderPareto): void {
  if (cache.size >= 20) cache.clear()
  cache.set(key, value)
}

export function clearParetoCache(): void {
  cache.clear()
}
