import { useQueryClient } from '@tanstack/react-query'
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, refreshSession, setAccessToken, setSessionEndHandler } from '../api/client'
import type { AuthResponse, Role, User } from '../api/types'

interface AuthState {
  user: User | null
  ready: boolean
  isStaff: boolean
  isAdmin: boolean
  signIn: (session: AuthResponse) => void
  signOut: () => Promise<void>
  setUser: (user: User) => void
}

const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [ready, setReady] = useState(false)
  const queryClient = useQueryClient()

  const clear = useCallback(() => {
    setAccessToken(null)
    setUser(null)
    queryClient.clear() // the next person at this computer must not see cached tickets
  }, [queryClient])

  useEffect(() => {
    setSessionEndHandler(clear)
    refreshSession()
      .then((session) => setUser(session.user))
      .catch(() => {})
      .finally(() => setReady(true))
  }, [clear])

  const value = useMemo<AuthState>(
    () => ({
      user,
      ready,
      isAdmin: user?.role === 'ADMIN',
      isStaff: user?.role === 'ADMIN' || user?.role === 'SUPPORT_ENGINEER',
      setUser,
      signIn: (session) => {
        queryClient.clear()
        setAccessToken(session.accessToken)
        setUser(session.user)
      },
      signOut: async () => {
        await api.post('/auth/logout').catch(() => {})
        clear()
      },
    }),
    [user, ready, queryClient, clear],
  )
  return <AuthContext value={value}>{children}</AuthContext>
}

export function useAuth(): AuthState {
  const context = useContext(AuthContext)
  if (!context) throw new Error('useAuth must be used inside AuthProvider')
  return context
}

export function useUser(): User {
  const { user } = useAuth()
  if (!user) throw new Error('This page requires a signed-in user')
  return user
}

export const roleLabel: Record<Role, string> = { ADMIN: 'Administrator', SUPPORT_ENGINEER: 'Support engineer', EMPLOYEE: 'Employee' }
