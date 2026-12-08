import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Bell, CheckCheck, CircleUser, MessageSquare, RefreshCw, Ticket, TriangleAlert, type LucideIcon } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api/client'
import type { Notification, Page } from '../api/types'
import { Button, Card, cx, Empty, PageHeader, Pagination, QueryView, Tabs } from '../components/ui'
import { timeAgo } from '../lib/format'
import { useAction } from '../lib/hooks'

const icons: Record<string, LucideIcon> = {
  TICKET_CREATED: Ticket, TICKET_ASSIGNED: CircleUser, STATUS_CHANGED: RefreshCw, NEW_COMMENT: MessageSquare, SLA_WARNING: TriangleAlert, SLA_ESCALATION: TriangleAlert,
}

export function NotificationsPage() {
  const navigate = useNavigate()
  const [view, setView] = useState<'all' | 'unread'>('all')
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: ['notifications', view, page], placeholderData: keepPreviousData,
    queryFn: () => api.get<Page<Notification>>('/notifications', { unreadOnly: view === 'unread', page }),
  })
  const read = useAction((id: string) => api.post(`/notifications/${id}/read`), { refresh: ['notifications'] })
  const readAll = useAction(() => api.post('/notifications/read-all'), { refresh: ['notifications'] })
  const open = (n: Notification) => {
    if (!n.read) read.mutate(n.id)
    if (n.ticketId) void navigate(`/tickets/${n.ticketId}`)
  }
  return (
    <>
      <PageHeader title="Notifications"><Button variant="secondary" icon={CheckCheck} busy={readAll.isPending} onClick={() => readAll.mutate()}>Mark all as read</Button></PageHeader>
      <Card flush>
        <Tabs value={view} onChange={(v) => { setView(v); setPage(0) }} tabs={[{ value: 'all', label: 'All' }, { value: 'unread', label: 'Unread' }]} />
        <QueryView query={query}>
          {(data) => data.items.length === 0 ? <Empty icon={Bell} title="You are up to date" /> : (
            <>
              <ul className="divide-y">
                {data.items.map((n) => {
                  const Icon = icons[n.type] ?? Bell
                  return (
                    <li key={n.id}>
                      <button type="button" onClick={() => open(n)} className="flex w-full items-start gap-3 px-4 py-3 text-left hover:bg-raised/60">
                        <Icon size={18} aria-hidden className={cx('mt-0.5 shrink-0', n.type === 'SLA_ESCALATION' ? 'text-bad' : n.type === 'SLA_WARNING' ? 'text-warn' : 'text-muted')} />
                        <span className="min-w-0 flex-1"><span className={cx('block', !n.read && 'font-semibold')}>{n.title}</span><span className="block text-muted">{n.message}</span></span>
                        <span className="shrink-0 text-xs text-muted">{timeAgo(n.createdAt)}</span>
                        <span className={cx('mt-1.5 size-2 shrink-0 rounded-full', !n.read && 'bg-accent')}>{!n.read && <span className="sr-only">Unread</span>}</span>
                      </button>
                    </li>
                  )
                })}
              </ul>
              <Pagination {...data} onChange={setPage} />
            </>
          )}
        </QueryView>
      </Card>
    </>
  )
}
