export interface DataScopeInfo {
  restricted: boolean
  operation: string
  roles: string[]
}

export interface MenuNode {
  id: number
  parent_id: number
  label: string
  path: string
  icon: string
  permission: string
  menu_type: number
  sort_no: number
  children: MenuNode[]
}

export interface UserProfile {
  id: number
  username: string
  real_name: string
  roles: string[]
  permissions: string[]
  menus?: MenuNode[]
  data_scope?: DataScopeInfo
}

export interface AuthSession {
  token: string
  expires_at: number
  user: UserProfile
}

export interface UserRow {
  id: number
  username: string
  real_name: string
  status: number
  remark: string
  last_login_time: string
  create_time: string
  roles: RoleBrief[]
  menu_ids?: number[]
}

export interface RoleBrief {
  id: number
  role_name: string
}

export interface RoleOption {
  id: number
  role_name: string
  sort_no: number
  status: number
  remark?: string
}

export interface UserPage {
  rows: UserRow[]
  total: number
  page: number
  page_size: number
  total_pages: number
}