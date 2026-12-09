export interface DataScopeInfo {
  restricted: boolean
  operation: string
  roles: string[]
}

export interface UserProfile {
  id: number
  username: string
  real_name: string
  roles: string[]
  permissions: string[]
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