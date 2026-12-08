import { request } from './http'
import type { PageResult, Product, ProductForm, ProductQuery } from '@/types/api'

export function fetchProducts(params: ProductQuery) {
  return request<PageResult<Product>>({ url: '/api/products', method: 'get', params })
}

export function fetchProduct(id: number) {
  return request<Product>({ url: `/api/products/${id}`, method: 'get' })
}

export function createProduct(data: ProductForm) {
  return request<Product>({ url: '/api/products', method: 'post', data })
}

export function updateProduct(id: number, data: ProductForm) {
  return request<Product>({ url: `/api/products/${id}`, method: 'put', data })
}

export function deleteProduct(id: number) {
  return request<void>({ url: `/api/products/${id}`, method: 'delete' })
}

export function fetchCategories() {
  return request<string[]>({ url: '/api/products/categories', method: 'get' })
}
