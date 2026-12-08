import {
  ArrowDown, ArrowUp, ChevronsUp, CircleCheck, CircleDashed, CircleDot, CirclePause, CircleUser, Clock, Equal, Lock, RotateCcw, ScanSearch, TriangleAlert,
  type LucideIcon,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import type { Priority, SlaState, Source, Status, TicketSummary } from '../api/types'
import { formatDateTime, label, percent, timeAgo } from '../lib/format'
import { Avatar, Badge, Table, type Tone } from './ui'

const statusLook: Record<Status, [Tone, LucideIcon]> = {
  OPEN: ['info', CircleDashed], TRIAGED: ['info', ScanSearch], ASSIGNED: ['accent', CircleUser], IN_PROGRESS: ['accent', CircleDot],
  WAITING_FOR_USER: ['warn', CirclePause], RESOLVED: ['good', CircleCheck], CLOSED: ['neutral', Lock], REOPENED: ['warn', RotateCcw],
}
const priorityLook: Record<Priority, [Tone, LucideIcon]> = {
  CRITICAL: ['bad', ChevronsUp], HIGH: ['warn', ArrowUp], MEDIUM: ['neutral', Equal], LOW: ['neutral', ArrowDown],
}
const slaLook: Record<SlaState, [Tone, LucideIcon, string]> = {
  ON_TRACK: ['neutral', Clock, 'On track'], AT_RISK: ['warn', TriangleAlert, 'At risk'], BREACHED: ['bad', TriangleAlert, 'Target missed'],
  PAUSED: ['neutral', CirclePause, 'Paused'], MET: ['good', CircleCheck, 'Met'],
}

export const StatusBadge = ({ status }: { status: Status }) => <Badge tone={statusLook[status][0]} icon={statusLook[status][1]}>{label(status)}</Badge>
export const PriorityBadge = ({ priority }: { priority: Priority }) => <Badge tone={priorityLook[priority][0]} icon={priorityLook[priority][1]}>{label(priority)}</Badge>
export const SlaBadge = ({ state }: { state: SlaState }) => <Badge tone={slaLook[state][0]} icon={slaLook[state][1]}>{slaLook[state][2]}</Badge>

export const TicketTable = ({ tickets, showRequester = true }: { tickets: TicketSummary[]; showRequester?: boolean }) => (
  <Table head={['Ticket', 'Status', 'Priority', 'Category', ...(showRequester ? ['Requester'] : []), 'Assignee', 'SLA', 'Created']}>
    {tickets.map((t) => (
      <tr key={t.id} className="relative transition hover:bg-raised/60">
        <td className="w-full min-w-64">
          {/* The link's ::after covers the row, so the whole row is clickable without a click handler. */}
          <Link to={`/tickets/${t.id}`} className="font-medium after:absolute after:inset-0">
            <span className="mr-2 font-normal text-muted tabular-nums">{t.reference}</span>{t.title}
          </Link>
        </td>
        <td><StatusBadge status={t.status} /></td>
        <td><PriorityBadge priority={t.priority} /></td>
        <td className="text-muted">{label(t.category)}</td>
        {showRequester && <td className="whitespace-nowrap">{t.requester.fullName}</td>}
        <td className="whitespace-nowrap">
          {t.assignee ? <span className="flex items-center gap-2"><Avatar name={t.assignee.fullName} />{t.assignee.fullName}</span> : <span className="text-muted">Unassigned</span>}
        </td>
        <td><SlaBadge state={t.sla.state} /></td>
        <td className="whitespace-nowrap text-muted" title={formatDateTime(t.createdAt)}>{timeAgo(t.createdAt)}</td>
      </tr>
    ))}
  </Table>
)

export const SourceList = ({ sources }: { sources: Source[] }) => (
  <ul className="space-y-2">
    {sources.map((s) => (
      <li key={s.number}>
        <details className="rounded-md border px-3 py-2">
          <summary className="cursor-pointer">
            <span className="font-medium">[{s.number}] {s.documentTitle}</span>
            <span className="text-muted"> – {s.heading} ({percent(s.score)} match)</span>
          </summary>
          <p className="mt-2 whitespace-pre-line text-muted">{s.excerpt}</p>
          <Link to={`/knowledge/${s.documentId}`} className="mt-2 inline-block font-medium text-accent-text hover:underline">Open document</Link>
        </details>
      </li>
    ))}
  </ul>
)
