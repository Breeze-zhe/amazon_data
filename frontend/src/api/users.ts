import { request } from './http'
import type { MenuNode, RoleOption, UserPage } from '@/types/auth'

export interface UserPayload {
  username?: string
  password?: string
  real_name: string
  status: number
  remark: string
  role_ids: number[]
  menu_ids?: number[]
}

export const fetchUsers = (params: { page: number; page_size: number; search?: string }) =>
  request<UserPage>({ url: '/api/users', method: 'get', params })

export const createUser = (data: UserPayload) =>
  request<{ id: number }>({ url: '/api/users', method: 'post', data })

export const updateUser = (id: number, data: Record<string, unknown>) =>
  request<void>({ url: `/api/users/${id}`, method: 'patch', data })

export const deactivateUser = (id: number) =>
  request<{ logical_delete: boolean }>({ url: `/api/users/${id}`, method: 'delete' })

export const fetchRoles = () =>
  request<{ roles: RoleOption[] }>({ url: '/api/roles', method: 'get' })

export const fetchMenus = () =>
  request<{ menus: MenuNode[] }>({ url: '/api/menus', method: 'get' })