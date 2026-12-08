import axios, { AxiosError, type AxiosRequestConfig, type InternalAxiosRequestConfig } from 'axios'
import type { AuthResponse } from './types'

interface Envelope<T> {
  success: boolean
  data?: T
  error?: { code: string; message: string; fieldErrors?: Record<string, string>; requestId?: string }
}

/** The access token lives in memory only, out of reach of anything that can read browser storage. */
let accessToken: string | null = null
let onSessionEnd: () => void = () => {}

export const setAccessToken = (token: string | null) => {
  accessToken = token
}
export const setSessionEndHandler = (handler: () => void) => {
  onSessionEnd = handler
}

const http = axios.create({ baseURL: '/api/v1', paramsSerializer: { indexes: null } })

http.interceptors.request.use((config) => {
  // Auth endpoints that work without a token would be refused if an expired one were attached.
  if (accessToken && !isSessionCall(config.url)) config.headers.Authorization = `Bearer ${accessToken}`
  return config
})

const isSessionCall = (url?: string) => /^\/auth\/(login|register|refresh|logout)$/.test(url ?? '')

let refreshing: Promise<AuthResponse> | null = null

/** All callers share one request: each refresh token is valid for a single use. */
export function refreshSession(): Promise<AuthResponse> {
  refreshing ??= http
    .post<Envelope<AuthResponse>>('/auth/refresh')
    .then((r) => {
      const session = r.data.data!
      setAccessToken(session.accessToken)
      return session
    })
    .finally(() => {
      refreshing = null
    })
  return refreshing
}

http.interceptors.response.use(undefined, async (error: AxiosError) => {
  const config = error.config as (InternalAxiosRequestConfig & { retried?: boolean }) | undefined
  if (error.response?.status === 401 && config && !config.retried && !isSessionCall(config.url)) {
    config.retried = true
    try {
      await refreshSession()
    } catch (refreshError) {
      // Only a refused refresh ends the session; a network hiccup does not.
      if (axios.isAxiosError(refreshError) && refreshError.response?.status === 401) onSessionEnd()
      throw error
    }
    return http(config)
  }
  throw error
})

async function call<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await http.request<Envelope<T>>(config)
  return response.data.data as T
}

export const api = {
  get: <T>(url: string, params?: object) => call<T>({ url, params }),
  post: <T>(url: string, data?: unknown, params?: object) => call<T>({ method: 'POST', url, data, params }),
  put: <T>(url: string, data?: unknown) => call<T>({ method: 'PUT', url, data }),
  delete: <T>(url: string) => call<T>({ method: 'DELETE', url }),
  async download(url: string, fileName: string) {
    const response = await http.get<Blob>(url, { responseType: 'blob' })
    const href = URL.createObjectURL(response.data)
    const link = Object.assign(document.createElement('a'), { href, download: fileName })
    link.click()
    URL.revokeObjectURL(href)
  },
}

export function errorStatus(error: unknown): number | undefined {
  return axios.isAxiosError(error) ? error.response?.status : undefined
}

export function errorMessage(error: unknown): string {
  if (axios.isAxiosError<Envelope<unknown>>(error)) {
    const detail = error.response?.data?.error
    if (detail?.fieldErrors) {
      const [field, message] = Object.entries(detail.fieldErrors)[0] ?? []
      if (field) return `${field}: ${message}`
    }
    if (detail?.message) return detail.message
    if (!error.response || error.response.status >= 502) return 'The server cannot be reached. Check that the backend is running.'
  }
  return 'Something went wrong. Please try again.'
}

export function fieldErrors(error: unknown): Record<string, string> {
  return axios.isAxiosError<Envelope<unknown>>(error) ? (error.response?.data?.error?.fieldErrors ?? {}) : {}
}
