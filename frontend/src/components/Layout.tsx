import { useQuery } from '@tanstack/react-query'
import {
  Bell, BookOpen, Building2, ChartLine, CopyCheck, LayoutDashboard, LogOut, Menu, MessagesSquare, Moon, Plus, Settings, Sparkles, Sun, Ticket, Timer, Users, X,
  type LucideIcon,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { api } from '../api/client'
import type { AiStatus, Role } from '../api/types'
import { roleLabel, useAuth, useUser } from '../lib/auth'
import { useTheme } from '../lib/hooks'
import { Avatar, buttonClass, cx, IconButton } from './ui'

const STAFF: Role[] = ['ADMIN', 'SUPPORT_ENGINEER']
const ADMIN: Role[] = ['ADMIN']

const groups: { title: string; items: { to: string; text: string; icon: LucideIcon; roles?: Role[] }[] }[] = [
  {
    title: 'Support',
    items: [
      { to: '/', text: 'Dashboard', icon: LayoutDashboard },
      { to: '/tickets', text: 'Tickets', icon: Ticket },
      { to: '/sla', text: 'SLA monitoring', icon: Timer, roles: STAFF },
      { to: '/notifications', text: 'Notifications', icon: Bell },
    ],
  },
  {
    title: 'Intelligence',
    items: [
      { to: '/assistant', text: 'Knowledge assistant', icon: MessagesSquare },
      { to: '/knowledge', text: 'Knowledge base', icon: BookOpen },
      { to: '/ai-analysis', text: 'Ticket analysis', icon: Sparkles, roles: STAFF },
      { to: '/duplicates', text: 'Duplicates', icon: CopyCheck },
      { to: '/analytics', text: 'Analytics', icon: ChartLine, roles: ADMIN },
    ],
  },
  {
    title: 'Organisation',
    items: [
      { to: '/users', text: 'Users', icon: Users, roles: ADMIN },
      { to: '/departments', text: 'Departments', icon: Building2, roles: ADMIN },
      { to: '/settings', text: 'Settings', icon: Settings },
    ],
  },
]

export const Logo = () => (
  <span className="flex items-center gap-2 text-base font-semibold tracking-tight">
    <img src="/favicon.svg" alt="" className="size-6" />ResolveIQ
  </span>
)

export function Layout() {
  const user = useUser()
  const { signOut } = useAuth()
  const { theme, toggle } = useTheme()
  const [open, setOpen] = useState(false)
  const { pathname } = useLocation()
  useEffect(() => setOpen(false), [pathname])

  const unread = useQuery({ queryKey: ['notifications', 'unread'], queryFn: () => api.get<number>('/notifications/unread-count'), refetchInterval: 30_000 })
  const ai = useQuery({ queryKey: ['ai-status'], queryFn: () => api.get<AiStatus>('/ai/status'), refetchInterval: 60_000 })

  return (
    <div className="min-h-screen lg:pl-60">
      <a href="#main" className="sr-only z-50 rounded bg-accent px-3 py-2 text-accent-ink focus:not-sr-only focus:fixed focus:top-2 focus:left-2">Skip to content</a>
      {open && <div className="fixed inset-0 z-30 bg-black/50 lg:hidden" onClick={() => setOpen(false)} />}
      <aside className={cx('fixed inset-y-0 left-0 z-40 flex w-60 flex-col border-r bg-surface transition-transform lg:visible lg:translate-x-0', open ? 'translate-x-0' : 'invisible -translate-x-full')}>
        <div className="flex h-14 items-center justify-between pr-2 pl-4">
          <Link to="/"><Logo /></Link>
          <IconButton icon={X} title="Close menu" className="lg:hidden" onClick={() => setOpen(false)} />
        </div>
        <nav aria-label="Main" className="flex-1 space-y-5 overflow-y-auto px-2 py-3">
          {groups.map((group) => (
            <div key={group.title}>
              <p className="mb-1 px-2 text-xs text-muted">{group.title}</p>
              {group.items.filter((i) => !i.roles || i.roles.includes(user.role)).map(({ to, text, icon: Icon }) => (
                <NavLink key={to} to={to} end={to === '/'}
                  className={({ isActive }) => cx('flex h-8 items-center gap-2.5 rounded-md px-2 font-medium transition', isActive ? 'bg-accent-soft text-accent-text' : 'text-muted hover:bg-raised hover:text-ink')}>
                  <Icon size={16} aria-hidden />{text}
                  {to === '/notifications' && !!unread.data && (
                    <span className="ml-auto rounded-full bg-accent px-1.5 text-xs text-accent-ink">{unread.data}<span className="sr-only"> unread</span></span>
                  )}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        {ai.data && (
          <p className="mx-3 mb-2 flex items-start gap-2 rounded-md bg-raised px-2.5 py-2 text-xs text-muted" title={ai.data.message}>
            <span aria-hidden className={cx('mt-1 size-2 shrink-0 rounded-full', ai.data.chatAvailable ? 'bg-good' : 'bg-warn')} />
            {ai.data.chatAvailable ? `AI model: ${ai.data.chatModel}` : 'AI model offline, rule-based engine active'}
          </p>
        )}
        <div className="flex items-center gap-2 border-t p-3">
          <Avatar name={user.fullName} />
          <div className="min-w-0 flex-1 leading-tight">
            <p className="truncate font-medium">{user.fullName}</p>
            <p className="truncate text-xs text-muted">{roleLabel[user.role]}</p>
          </div>
          <IconButton icon={LogOut} title="Sign out" onClick={() => void signOut()} />
        </div>
      </aside>

      <header className="sticky top-0 z-20 flex h-14 items-center gap-2 border-b bg-surface/95 px-4 backdrop-blur lg:px-8">
        <IconButton icon={Menu} title="Open menu" className="lg:hidden" onClick={() => setOpen(true)} />
        <div className="flex-1 lg:hidden"><Logo /></div>
        <div className="ml-auto flex items-center gap-1">
          <IconButton icon={theme === 'dark' ? Sun : Moon} title={theme === 'dark' ? 'Use light mode' : 'Use dark mode'} onClick={toggle} />
          <Link to="/tickets/new" className={buttonClass()}><Plus size={16} aria-hidden /><span className="max-sm:sr-only">New ticket</span></Link>
        </div>
      </header>
      <main id="main" className="mx-auto max-w-7xl p-4 lg:p-8"><Outlet /></main>
    </div>
  )
}
