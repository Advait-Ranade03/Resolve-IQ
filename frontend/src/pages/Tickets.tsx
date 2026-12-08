import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Search, SearchX } from 'lucide-react'
import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from '../api/client'
import { CATEGORIES, PRIORITIES, STATUSES, type Page, type Ref, type TicketSummary } from '../api/types'
import { TicketTable } from '../components/ticket'
import { Button, Card, Empty, Input, Options, PageHeader, Pagination, QueryView, Select } from '../components/ui'
import { useAuth } from '../lib/auth'
import { useDebounced } from '../lib/hooks'

const FILTERS = ['q', 'status', 'priority', 'category', 'departmentId', 'scope', 'overdue'] as const

/** Filters live in the URL, so a filtered list can be bookmarked, shared and reached with "back". */
export function TicketsPage() {
  const { isStaff } = useAuth()
  const [params, setParams] = useSearchParams()
  const [text, setText] = useState(params.get('q') ?? '')
  const search = useDebounced(text)

  const set = (key: string, value: string) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous)
      if (value) next.set(key, value)
      else next.delete(key)
      if (key !== 'page') next.delete('page')
      return next
    }, { replace: true })

  useEffect(() => {
    if (search !== (params.get('q') ?? '')) set('q', search)
    // Only typing should trigger this, not other filter changes.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [search])

  const request = {
    ...Object.fromEntries(FILTERS.map((key) => [key, params.get(key) ?? undefined])),
    page: Number(params.get('page') ?? 0),
    sort: params.get('sort') ?? 'createdAt,desc',
    size: 15,
  }
  const query = useQuery({ queryKey: ['tickets', request], queryFn: () => api.get<Page<TicketSummary>>('/tickets', request), placeholderData: keepPreviousData })
  const departments = useQuery({
    queryKey: ['registration-info'], enabled: isStaff,
    queryFn: () => api.get<{ organizationName: string; departments: Ref[] }>('/public/registration-info'),
  })
  const filtered = FILTERS.some((key) => params.has(key))
  const select = (key: string, name: string, children: React.ReactNode) => (
    <Select aria-label={name} className="w-auto!" value={params.get(key) ?? ''} onChange={(e) => set(key, e.target.value)}>{children}</Select>
  )

  return (
    <>
      <PageHeader title={isStaff ? 'Tickets' : 'My tickets'} />
      <Card flush>
        <div className="flex flex-wrap gap-2 border-b p-3">
          <div className="relative min-w-52 flex-1">
            <Search size={16} aria-hidden className="absolute top-2.5 left-3 text-muted" />
            <Input type="search" aria-label="Search tickets" placeholder="Search by text or INC number" className="pl-9" value={text} onChange={(e) => setText(e.target.value)} />
          </div>
          {isStaff && select('scope', 'Scope', <>
            <option value="">All tickets</option><option value="ASSIGNED_TO_ME">Assigned to me</option>
            <option value="UNASSIGNED">Unassigned</option><option value="REQUESTED_BY_ME">Requested by me</option>
          </>)}
          {select('status', 'Status', <Options all="Any status" values={STATUSES} />)}
          {select('priority', 'Priority', <Options all="Any priority" values={PRIORITIES} />)}
          {select('category', 'Category', <Options all="Any category" values={CATEGORIES} />)}
          {isStaff && select('departmentId', 'Department', <>
            <option value="">Any department</option>
            {departments.data?.departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
          </>)}
          {select('overdue', 'Deadline', <><option value="">Any deadline</option><option value="true">Overdue only</option></>)}
          <Select aria-label="Sort by" className="w-auto!" value={request.sort} onChange={(e) => set('sort', e.target.value)}>
            <option value="createdAt,desc">Newest first</option><option value="createdAt,asc">Oldest first</option>
            <option value="updatedAt,desc">Recently updated</option><option value="priority,desc">Highest priority</option><option value="due,asc">Due first</option>
          </Select>
          {filtered && <Button variant="ghost" onClick={() => { setText(''); setParams({}) }}>Clear filters</Button>}
        </div>
        <QueryView query={query} rows={8}>
          {(page) => (
            <>
              {page.items.length
                ? <TicketTable tickets={page.items} showRequester={isStaff} />
                : <Empty icon={SearchX} title="No tickets found">{filtered ? 'Try fewer or different filters.' : 'Tickets will appear here once they are created.'}</Empty>}
              <Pagination {...page} onChange={(p) => set('page', p ? String(p) : '')} />
            </>
          )}
        </QueryView>
      </Card>
    </>
  )
}
