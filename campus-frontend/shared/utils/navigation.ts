type BuildEnvironment = { VITE_ADMIN_ORIGIN?: string; VITE_H5_ORIGIN?: string; DEV?: boolean }
const environment = (import.meta as ImportMeta & { env: BuildEnvironment }).env

export function appUrl(app: 'admin' | 'h5', path: string) {
  const configured = app === 'admin' ? environment.VITE_ADMIN_ORIGIN : environment.VITE_H5_ORIGIN
  const url = new URL(path, configured || window.location.origin)
  if (!configured && environment.DEV) url.port = app === 'admin' ? '3000' : '3001'
  return url
}
