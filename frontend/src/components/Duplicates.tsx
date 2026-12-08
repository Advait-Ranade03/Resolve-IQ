import { CopyCheck } from 'lucide-react'
import type { ReactNode } from 'react'
import { Link } from 'react-router-dom'
import type { DuplicateCandidate, DuplicateResult } from '../api/types'
import { label, percent, timeAgo } from '../lib/format'
import { PriorityBadge, StatusBadge } from './ticket'
import { Empty } from './ui'

export const modeText = (mode: DuplicateResult['searchMode']) => (mode === 'SEMANTIC' ? 'Compared by meaning' : 'Compared by keywords')

export function Candidate({ c }: { c: DuplicateCandidate }) {
  return (
    <div className="min-w-0">
      {c.ticketId
        ? <Link to={`/tickets/${c.ticketId}`} className="font-medium hover:underline"><span className="mr-1.5 font-normal text-muted">{c.reference}</span>{c.title}</Link>
        : <p className="font-medium"><span className="mr-1.5 font-normal text-muted">{c.reference}</span>{label(c.category)} issue reported by a colleague</p>}
      <p className="mt-1 flex flex-wrap items-center gap-1.5"><StatusBadge status={c.status} /><PriorityBadge priority={c.priority} /><span className="text-xs text-muted">{timeAgo(c.createdAt)}</span></p>
    </div>
  )
}

export function DuplicateList({ result, action }: { result: DuplicateResult; action?: (c: DuplicateCandidate) => ReactNode }) {
  if (result.candidates.length === 0) return <Empty icon={CopyCheck} title="No similar open tickets" />
  return (
    <>
      <ul className="divide-y">
        {result.candidates.map((c) => (
          <li key={c.reference} className="flex items-start justify-between gap-3 px-4 py-3">
            <Candidate c={c} />
            <div className="shrink-0 space-y-1 text-right">
              <p className="font-semibold tabular-nums">{percent(c.similarity)}</p>
              {action?.(c)}
            </div>
          </li>
        ))}
      </ul>
      <p className="border-t px-4 py-2 text-xs text-muted">{modeText(result.searchMode)}. Shown from {percent(result.threshold)} similarity.</p>
    </>
  )
}
