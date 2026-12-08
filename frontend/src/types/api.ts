export interface ApiResult<T> {
  code: number
  message: string
  data: T | null
}

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export interface Product {
  id?: number
  asin: string
  title: string
  brand?: string | null
  category?: string | null
  price?: number | null
  rating?: number | null
  reviewCount?: number | null
  seller?: string | null
  bsr?: number | null
  createdAt?: string
  updatedAt?: string
}

/** 表单只带业务字段，数值留空时不提交（后端按 null 处理） */
export interface ProductForm {
  asin: string
  title: string
  brand?: string
  category?: string
  price?: number
  rating?: number
  reviewCount?: number
  seller?: string
  bsr?: number
}

export interface ProductQuery {
  page: number
  size: number
  keyword?: string
  category?: string
  minPrice?: number
  maxPrice?: number
  sortField?: string
  sortOrder?: 'asc' | 'desc'
}
