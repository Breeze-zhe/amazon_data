import { request } from './http'
import type { Row, TodoPage } from '@/types/business'

export interface TodoCreateForm {
  create_date: string
  content: string
  status: string
  end_date: string
  important: string
  remark: string
}

export const fetchTodoList = (metric = '') =>
  request<TodoPage>({ url: '/api/todo-list', method: 'get', params: { metric } })

export const createTodo = (data: TodoCreateForm) =>
  request<{ row: Row; message: string }>({ url: '/api/todo-list', method: 'post', data })

export const completeTodo = (id: number | string) =>
  request<{ row: Row; message: string }>({ url: `/api/todo-list/${id}/complete`, method: 'patch' })