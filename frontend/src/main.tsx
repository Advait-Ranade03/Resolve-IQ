import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { errorStatus } from './api/client'
import { App } from './App'
import './index.css'
import { AuthProvider } from './lib/auth'
import { applyStoredTheme } from './lib/hooks'

applyStoredTheme()

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 10_000,
      // Repeating a request the server has refused cannot help.
      retry: (count, error) => count < 2 && (errorStatus(error) ?? 500) >= 500,
    },
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <App />
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
