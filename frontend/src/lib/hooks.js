import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { createContext, useContext, useEffect, useState } from 'react'
import { api } from './api'

export const ToastContext = createContext(() => {})
export const useToast = () => useContext(ToastContext)

export const useGet = (path, params, opts) =>
  useQuery({ queryKey: [path, params ?? {}], queryFn: () => api.get(path, params), ...opts })

/**
 * Runs a change and then reloads whatever is on screen: one posting can affect stock,
 * invoices and reports at once, so nothing cached is trusted afterwards.
 */
export function useAction(fn, { success, onSuccess, silent } = {}) {
  const client = useQueryClient()
  const toast = useToast()
  return useMutation({
    mutationFn: fn,
    onSuccess: async (data, vars) => {
      await client.invalidateQueries()
      if (success) toast(success)
      onSuccess?.(data, vars)
    },
    onError: (e) => { if (!silent) toast(e.message, 'error') },
  })
}

export function useDebounced(value, delay = 250) {
  const [current, setCurrent] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setCurrent(value), delay)
    return () => clearTimeout(t)
  }, [value, delay])
  return current
}
