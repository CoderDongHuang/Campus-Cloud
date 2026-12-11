import axios, { AxiosError } from 'axios'
import type { InternalAxiosRequestConfig } from 'axios'
import { appUrl } from './navigation'

type RetryConfig = InternalAxiosRequestConfig & { _retry?: boolean }
const http = axios.create({ baseURL: '/api/v1', timeout: 15000 })
let refreshing: Promise<string> | null = null

function clearSession() {
  for (const key of ['accessToken', 'refreshToken', 'userId', 'userType', 'nickname']) localStorage.removeItem(key)
}

async function retryUnauthorized(error: AxiosError) {
  const config = error.config as RetryConfig | undefined
  if (!config || config._retry || /^\/auth\/(login(?:\/sms)?|register|refresh|sms\/send|logout)$/.test(config.url || '')) throw error
  config._retry = true
  if (!refreshing) {
    refreshing = (async () => {
      try {
        const refreshToken = localStorage.getItem('refreshToken')
        if (!refreshToken) throw error
        const response = await axios.post('/api/v1/auth/refresh', { refreshToken })
        const session = response.data.data
        if (response.data.code !== 200 || !session?.accessToken || !session?.refreshToken) throw error
        for (const key of ['accessToken', 'refreshToken', 'userId', 'userType', 'nickname']) {
          if (session[key] != null) localStorage.setItem(key, session[key])
        }
        return session.accessToken as string
      } catch (failure) {
        clearSession()
        const login = appUrl('admin', '/login')
        window.location.assign(login.toString())
        throw failure
      } finally {
        refreshing = null
      }
    })()
  }
  config.headers.Authorization = `Bearer ${await refreshing}`
  return http(config)
}

http.interceptors.request.use((config) => {
  config.url = config.url?.replace(/^\/api\/v1(?=\/|$)/, '')
  const token = localStorage.getItem('accessToken')
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})
http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body.code === 'number' && body.code !== 200) {
      const error = new AxiosError(body.message || '请求失败', String(body.code), response.config, response.request, response)
      if (body.code === 401) return retryUnauthorized(error)
      throw error
    }
    return response
  },
  (error: AxiosError) => {
    const body = error.response?.data as { message?: string } | undefined
    if (body?.message) error.message = body.message
    return error.response?.status === 401 ? retryUnauthorized(error) : Promise.reject(error)
  },
)
export default http
