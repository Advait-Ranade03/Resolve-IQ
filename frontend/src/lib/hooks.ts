import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { toast } from 'sonner'
import { errorMessage } from '../api/client'

/** A mutation that reports its result as a toast and refreshes the given queries. */
export function useAction<TInput = void, TResult = unknown>(
  action: (input: TInput) => Promise<TResult>,
  options: { success?: string; refresh?: string[]; onSuccess?: (result: TResult) => void; quiet?: boolean } = {},
) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: action,
    onSuccess: (result) => {
      if (options.success) toast.success(options.success)
      options.refresh?.forEach((key) => void queryClient.invalidateQueries({ queryKey: [key] }))
      options.onSuccess?.(result)
    },
    onError: (error) => {
      if (!options.quiet) toast.error(errorMessage(error))
    },
  })
}

export function useDebounced<T>(value: T, delay = 350): T {
  const [debounced, setDebounced] = useState(value)
  useEffect(() => {
    const timer = setTimeout(() => setDebounced(value), delay)
    return () => clearTimeout(timer)
  }, [value, delay])
  return debounced
}

type Theme = 'light' | 'dark'

const readTheme = (): Theme => {
  const stored = localStorage.getItem('theme')
  if (stored === 'light' || stored === 'dark') return stored
  return matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

export const applyStoredTheme = () => {
  document.documentElement.dataset.theme = readTheme()
}

export function useTheme() {
  const [theme, setTheme] = useState<Theme>(readTheme)
  return {
    theme,
    toggle: () => {
      const next = theme === 'dark' ? 'light' : 'dark'
      localStorage.setItem('theme', next)
      document.documentElement.dataset.theme = next
      setTheme(next)
    },
  }
}
