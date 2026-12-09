import { request } from './http'
import type { SettingsPage } from '@/types/business'

export interface TagGroupForm {
  group_name: string
  sort_no: number
  status: number
  remark: string
}

export interface TagForm {
  group_id: number | string
  tag_name: string
  color: string
  sort_no: number
  status: number
  remark: string
}

export const fetchTagGroups = (params: { page: number; page_size: number; search?: string }) =>
  request<SettingsPage>({ url: '/api/settings/tag-groups', method: 'get', params })

export const createTagGroup = (data: TagGroupForm) =>
  request<{ id: number }>({ url: '/api/settings/tag-groups', method: 'post', data })

export const updateTagGroup = (id: number | string, data: TagGroupForm) =>
  request<void>({ url: `/api/settings/tag-groups/${id}`, method: 'patch', data })

export const deactivateTagGroup = (id: number | string) =>
  request<{ logical_delete: boolean }>({ url: `/api/settings/tag-groups/${id}`, method: 'delete' })

export const fetchTags = (params: { page: number; page_size: number; search?: string }) =>
  request<SettingsPage>({ url: '/api/settings/tags', method: 'get', params })

export const createTag = (data: TagForm) =>
  request<{ id: number }>({ url: '/api/settings/tags', method: 'post', data })

export const updateTag = (id: number | string, data: TagForm) =>
  request<void>({ url: `/api/settings/tags/${id}`, method: 'patch', data })

export const deactivateTag = (id: number | string) =>
  request<{ logical_delete: boolean }>({ url: `/api/settings/tags/${id}`, method: 'delete' })