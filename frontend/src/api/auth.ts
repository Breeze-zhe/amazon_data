import { request } from './http'
import type { AuthSession, UserProfile } from '@/types/auth'

export const login = (username: string, password: string) =>
  request<AuthSession>({ url: '/api/auth/login', method: 'post', data: { username, password } })

export const fetchMe = () => request<UserProfile>({ url: '/api/auth/me', method: 'get' })

export const logout = () => request<{ message: string }>({ url: '/api/auth/logout', method: 'post' })