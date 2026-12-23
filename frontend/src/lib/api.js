// The access token lives only in memory. The browser keeps the refresh token in an httpOnly cookie.
let accessToken = null
let refreshing = null
let onSignedOut = () => {}

export class ApiError extends Error {
  constructor(status, body) {
    super(body?.detail ?? (status >= 500 ? 'The server cannot be reached or had a problem' : `Request failed (${status})`))
    this.status = status
    this.fields = body?.fields ?? {}
  }
}

export const setSignedOutHandler = (fn) => { onSignedOut = fn }

async function send(method, path, body) {
  const headers = {}
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  let res
  try {
    res = await fetch(`/api${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new ApiError(0, { detail: 'The server cannot be reached. Check your connection.' })
  }
  const text = await res.text()
  let data = null
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    // An error page from a proxy is not JSON; the status is enough.
  }
  if (!res.ok) throw new ApiError(res.status, data)
  return data
}

/** Gets a new access token. Parallel callers share one request. */
export function refresh() {
  refreshing ??= send('POST', '/auth/refresh')
    .then((session) => {
      accessToken = session.accessToken
      return session.user
    })
    .finally(() => { refreshing = null })
  return refreshing
}

async function request(method, path, body) {
  try {
    return await send(method, path, body)
  } catch (e) {
    if (e.status !== 401) throw e
    accessToken = null
    try {
      await refresh()
    } catch (refreshError) {
      if (refreshError.status === 401) onSignedOut()
      throw refreshError
    }
    return send(method, path, body)
  }
}

export const api = {
  get: (path, params) => request('GET', path + toQuery(params)),
  post: (path, body) => request('POST', path, body),
  put: (path, body) => request('PUT', path, body),
  delete: (path) => request('DELETE', path),
}

export async function login(username, password) {
  accessToken = null
  const session = await send('POST', '/auth/login', { username, password })
  accessToken = session.accessToken
  return session.user
}

export async function logout() {
  await send('POST', '/auth/logout')
  accessToken = null
}

function toQuery(params = {}) {
  const used = Object.entries(params).filter(([, v]) => v !== '' && v !== null && v !== undefined)
  return used.length ? `?${new URLSearchParams(used)}` : ''
}
