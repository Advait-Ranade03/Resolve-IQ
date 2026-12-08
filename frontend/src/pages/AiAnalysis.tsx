import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { ArrowRight, Sparkles } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import type { AiStatus, AnalysisItem, Page } from '../api/types'
import { DecisionBadge, isRunning } from '../components/AiPanel'
import { PriorityBadge } from '../components/ticket'
import { Badge, Card, Empty, PageHeader, Pagination, QueryView, Table } from '../components/ui'
import { label, percent, timeAgo } from '../lib/format'

/** Highlights only differences: agreement needs no attention. */
const Change = ({ from, to, children }: { from: string; to: string | null; children?: React.ReactNode }) =>
  !to || from === to ? <span className="text-muted">{label(from)}</span> : (
    <span className="inline-flex items-center gap-1.5"><span className="text-muted">{label(from)}</span><ArrowRight size={12} aria-label="suggested" className="text-muted" />{children ?? <strong className="font-medium">{label(to)}</strong>}</span>
  )

export function AiAnalysisPage() {
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: ['analyses', page], queryFn: () => api.get<Page<AnalysisItem>>('/ai/analyses', { page }), placeholderData: keepPreviousData,
    refetchInterval: (q) => (q.state.data?.items.some((i) => isRunning(i.recommendation)) ? 3000 : false),
  })
  const status = useQuery({ queryKey: ['ai-status'], queryFn: () => api.get<AiStatus>('/ai/status') })
  return (
    <>
      <PageHeader title="Ticket analysis" description="Every new ticket is analysed automatically. Suggestions change nothing until someone accepts them." />
      {status.data && !status.data.chatAvailable && <p className="mb-4 rounded-md bg-warn-soft px-4 py-3 text-warn">{status.data.message}</p>}
      <Card flush>
        <QueryView query={query} rows={8}>
          {(data) => data.items.length === 0 ? <Empty icon={Sparkles} title="No analyses yet" /> : (
            <>
              <Table head={['Ticket', 'Category', 'Priority', 'Suggested team', 'Confidence', 'Engine', 'Decision', 'Analysed']}>
                {data.items.map(({ ticket, currentCategory, currentPriority, recommendation: r }) => (
                  <tr key={r.id} className="relative hover:bg-raised/60">
                    <td className="w-full min-w-56"><Link to={`/tickets/${ticket.id}`} className="font-medium after:absolute after:inset-0"><span className="mr-2 font-normal text-muted">{ticket.reference}</span>{ticket.title}</Link></td>
                    <td className="whitespace-nowrap"><Change from={currentCategory} to={r.category} /></td>
                    <td className="whitespace-nowrap"><Change from={currentPriority} to={r.priority}>{r.priority && <PriorityBadge priority={r.priority} />}</Change></td>
                    <td className="whitespace-nowrap text-muted">{label(r.supportTeam)}</td>
                    <td className="tabular-nums">{percent(r.confidence)}</td>
                    <td className="whitespace-nowrap text-muted">{r.provider === 'rule-based' ? 'Rule-based' : (r.model ?? '–')}</td>
                    <td>{isRunning(r) ? <Badge tone="info">Analysing…</Badge> : r.status === 'FAILED' ? <Badge tone="bad">Failed</Badge> : <DecisionBadge decision={r.decision} />}</td>
                    <td className="whitespace-nowrap text-muted">{timeAgo(r.createdAt)}</td>
                  </tr>
                ))}
              </Table>
              <Pagination {...data} onChange={setPage} />
            </>
          )}
        </QueryView>
      </Card>
    </>
  )
}
