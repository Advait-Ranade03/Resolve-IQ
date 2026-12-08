import { useQuery } from '@tanstack/react-query'
import { Download, FileText, History, Lock, MessageSquare, Paperclip, Pencil, Send, Upload, UserPlus } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api } from '../api/client'
import {
  CATEGORIES, PRIORITIES, TEAMS,
  type Attachment, type Comment, type DuplicateResult, type Engineer, type HistoryEntry, type Status, type TicketDetail,
} from '../api/types'
import { AiPanel } from '../components/AiPanel'
import { DuplicateList } from '../components/Duplicates'
import { PriorityBadge, SlaBadge, StatusBadge } from '../components/ticket'
import { Avatar, Badge, Button, Card, cx, Empty, Field, Input, Modal, Options, QueryView, Select, Tabs, Textarea } from '../components/ui'
import { useUser } from '../lib/auth'
import { dueText, formatBytes, formatDateTime, label, timeAgo } from '../lib/format'
import { useAction } from '../lib/hooks'

const capitalise = (text: string) => text[0]!.toUpperCase() + text.slice(1)
const REFRESH = ['ticket', 'tickets', 'dashboard', 'duplicates']

const actionText: Partial<Record<Status, string>> = {
  TRIAGED: 'Mark as triaged', IN_PROGRESS: 'Start work', WAITING_FOR_USER: 'Wait for user', RESOLVED: 'Resolve', CLOSED: 'Close', REOPENED: 'Reopen',
}

function StatusActions({ detail }: { detail: TicketDetail }) {
  const user = useUser()
  const { id, status } = detail.ticket
  const { transitions, canClaim, canAssign } = detail.permissions
  const [dialog, setDialog] = useState<'resolve' | 'assign' | null>(null)
  const [notes, setNotes] = useState('')
  const [assignee, setAssignee] = useState('')
  const done = { refresh: REFRESH, onSuccess: () => setDialog(null), success: 'Ticket updated' }
  const change = useAction((body: { status: Status; resolutionNotes?: string }) => api.put(`/tickets/${id}/status`, body), done)
  const assign = useAction((assigneeId: string) => api.put(`/tickets/${id}/assignee`, { assigneeId }), done)
  const engineers = useQuery({ queryKey: ['engineers'], queryFn: () => api.get<Engineer[]>('/users/engineers'), enabled: canAssign })
  const primary: Status | undefined = (['RESOLVED', 'IN_PROGRESS', 'CLOSED'] as Status[]).find((s) => transitions.includes(s))

  return (
    <div className="flex flex-wrap gap-2">
      {canClaim && <Button icon={UserPlus} busy={assign.isPending} onClick={() => assign.mutate(user.id)}>Assign to me</Button>}
      {transitions.map((s) => (
        <Button key={s} variant={s === primary && !canClaim ? 'primary' : 'secondary'} busy={change.isPending && change.variables?.status === s}
          onClick={() => { if (s === 'RESOLVED') { setNotes(detail.resolutionNotes ?? ''); setDialog('resolve') } else change.mutate({ status: s }) }}>
          {s === 'IN_PROGRESS' && status === 'WAITING_FOR_USER' ? 'Resume work' : actionText[s]}
        </Button>
      ))}
      {canAssign && <Button variant="secondary" icon={UserPlus} onClick={() => { setAssignee(detail.ticket.assignee?.id ?? ''); setDialog('assign') }}>{detail.ticket.assignee ? 'Reassign' : 'Assign'}</Button>}
      {dialog === 'resolve' && (
        <Modal title={`Resolve ${detail.ticket.reference}`} onClose={() => setDialog(null)}>
          <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); change.mutate({ status: 'RESOLVED', resolutionNotes: notes }) }}>
            <Field label="Resolution notes" hint="The requester can read these.">{(p) => <Textarea {...p} required autoFocus rows={7} maxLength={10000} value={notes} onChange={(e) => setNotes(e.target.value)} />}</Field>
            <div className="flex justify-end gap-2"><Button variant="secondary" onClick={() => setDialog(null)}>Cancel</Button><Button type="submit" busy={change.isPending}>Resolve ticket</Button></div>
          </form>
        </Modal>
      )}
      {dialog === 'assign' && (
        <Modal title="Assign ticket" onClose={() => setDialog(null)}>
          <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); assign.mutate(assignee) }}>
            <Field label="Engineer">
              {(p) => (
                <Select {...p} required value={assignee} onChange={(e) => setAssignee(e.target.value)}>
                  <option value="" disabled>Choose an engineer</option>
                  {engineers.data?.map((e) => <option key={e.id} value={e.id}>{e.fullName} ({label(e.supportTeam)}, {e.activeTickets} active)</option>)}
                </Select>
              )}
            </Field>
            <div className="flex justify-end gap-2"><Button variant="secondary" onClick={() => setDialog(null)}>Cancel</Button><Button type="submit" busy={assign.isPending}>Assign</Button></div>
          </form>
        </Modal>
      )}
    </div>
  )
}

function Conversation({ detail }: { detail: TicketDetail }) {
  const { id, status } = detail.ticket
  const [body, setBody] = useState('')
  const [internal, setInternal] = useState(false)
  const query = useQuery({ queryKey: ['ticket', id, 'comments'], queryFn: () => api.get<Comment[]>(`/tickets/${id}/comments`), refetchInterval: 20_000 })
  const send = useAction(() => api.post(`/tickets/${id}/comments`, { body, internal }), { refresh: REFRESH, onSuccess: () => setBody('') })
  return (
    <>
      <QueryView query={query}>
        {(comments) => comments.length === 0 ? <Empty icon={MessageSquare} title="No messages yet" /> : (
          <ol className="divide-y">
            {comments.map((c) => (
              <li key={c.id} className={cx('flex gap-3 p-4', c.internal && 'bg-warn-soft/50')}>
                <Avatar name={c.author.fullName} />
                <div className="min-w-0 flex-1">
                  <p className="flex flex-wrap items-center gap-x-2">
                    <span className="font-medium">{c.author.fullName}</span>
                    {c.internal ? <Badge tone="warn" icon={Lock}>Internal note</Badge> : c.fromSupport && <Badge tone="accent">Support</Badge>}
                    <span className="text-xs text-muted" title={formatDateTime(c.createdAt)}>{timeAgo(c.createdAt)}</span>
                  </p>
                  <p className="mt-1 leading-relaxed break-words whitespace-pre-line">{c.body}</p>
                </div>
              </li>
            ))}
          </ol>
        )}
      </QueryView>
      {status === 'CLOSED' ? <p className="border-t p-4 text-muted">This ticket is closed. Reopen it to continue the conversation.</p> : (
        <form className="space-y-3 border-t p-4" onSubmit={(e) => { e.preventDefault(); send.mutate() }}>
          <Textarea aria-label="Message" required rows={3} maxLength={5000} placeholder={internal ? 'Visible to support staff only' : 'Write a reply'} value={body} onChange={(e) => setBody(e.target.value)} />
          <div className="flex items-center justify-between gap-3">
            {detail.permissions.staff
              ? <label className="flex items-center gap-2 text-muted"><input type="checkbox" className="accent-accent" checked={internal} onChange={(e) => setInternal(e.target.checked)} />Internal note</label>
              : <span />}
            <Button type="submit" icon={Send} busy={send.isPending} disabled={!body.trim()}>{internal ? 'Save note' : 'Send reply'}</Button>
          </div>
        </form>
      )}
    </>
  )
}

function Files({ detail }: { detail: TicketDetail }) {
  const { id, status } = detail.ticket
  const url = `/tickets/${id}/attachments`
  const query = useQuery({ queryKey: ['ticket', id, 'attachments'], queryFn: () => api.get<Attachment[]>(url) })
  const upload = useAction((file: File) => { const form = new FormData(); form.append('file', file); return api.post(url, form) }, { refresh: ['ticket'], success: 'File added' })
  const download = useAction((a: Attachment) => api.download(`${url}/${a.id}`, a.fileName))
  return (
    <>
      <QueryView query={query}>
        {(files) => files.length === 0 ? <Empty icon={Paperclip} title="No files">Screenshots and log files help support find the cause.</Empty> : (
          <ul className="divide-y">
            {files.map((a) => (
              <li key={a.id} className="flex items-center gap-3 px-4 py-3">
                <FileText size={18} className="shrink-0 text-muted" aria-hidden />
                <div className="min-w-0 flex-1"><p className="truncate font-medium">{a.fileName}</p><p className="text-xs text-muted">{formatBytes(a.sizeBytes)} · {a.uploadedBy.fullName} · {timeAgo(a.createdAt)}</p></div>
                <Button small variant="secondary" icon={Download} onClick={() => download.mutate(a)}>Download</Button>
              </li>
            ))}
          </ul>
        )}
      </QueryView>
      {status !== 'CLOSED' && (
        <div className="border-t p-4">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-md border px-3 py-2 font-medium focus-within:outline-2 focus-within:outline-accent hover:bg-raised">
            <Upload size={16} aria-hidden />{upload.isPending ? 'Uploading…' : 'Add a file'}
            <input type="file" className="sr-only" disabled={upload.isPending} accept=".png,.jpg,.jpeg,.gif,.pdf,.txt,.log,.csv,.docx,.xlsx"
              onChange={(e) => { const file = e.target.files?.[0]; if (file) upload.mutate(file); e.target.value = '' }} />
          </label>
          <span className="ml-3 text-xs text-muted">Images, PDF, text, CSV, DOCX or XLSX up to 10 MB</span>
        </div>
      )}
    </>
  )
}

function Activity({ id }: { id: string }) {
  const query = useQuery({ queryKey: ['ticket', id, 'history'], queryFn: () => api.get<HistoryEntry[]>(`/tickets/${id}/history`) })
  const value = (v: string | null) => (v && /^[A-Z_]+$/.test(v) ? label(v) : v)
  return (
    <QueryView query={query}>
      {(entries) => entries.length === 0 ? <Empty icon={History} title="No activity yet" /> : (
        <ol className="divide-y">
          {[...entries].reverse().map((h) => (
            <li key={h.id} className="flex items-baseline justify-between gap-4 px-4 py-2.5">
              <p className="min-w-0 break-words">
                <span className="font-medium">{h.actor}</span> <span className="text-muted">{label(h.action).toLowerCase().replace(/^ai\b/, 'AI').replace(/^sla\b/, 'SLA')}</span>
                {h.newValue && <>: {h.oldValue && <span className="text-muted">{value(h.oldValue)} → </span>}{value(h.newValue)}</>}
              </p>
              <time className="shrink-0 text-xs text-muted" dateTime={h.createdAt} title={formatDateTime(h.createdAt)}>{timeAgo(h.createdAt)}</time>
            </li>
          ))}
        </ol>
      )}
    </QueryView>
  )
}

function EditDialog({ detail, onClose }: { detail: TicketDetail; onClose: () => void }) {
  const { ticket, permissions } = detail
  const [form, setForm] = useState({ title: ticket.title, description: detail.description, category: ticket.category, priority: ticket.priority, supportTeam: ticket.supportTeam ?? 'SERVICE_DESK' })
  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })
  const save = useAction(async () => {
    if (permissions.canEdit && (form.title !== ticket.title || form.description !== detail.description)) {
      await api.put(`/tickets/${ticket.id}`, { title: form.title, description: form.description, version: detail.version })
    }
    if (permissions.canTriage && (form.category !== ticket.category || form.priority !== ticket.priority || form.supportTeam !== ticket.supportTeam)) {
      await api.put(`/tickets/${ticket.id}/classification`, { category: form.category, priority: form.priority, supportTeam: form.supportTeam })
    }
  }, { refresh: REFRESH, onSuccess: onClose, success: 'Ticket updated' })
  return (
    <Modal title={`Edit ${ticket.reference}`} onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        {permissions.canEdit && <>
          <Field label="Title">{(p) => <Input {...p} required minLength={5} maxLength={200} value={form.title} onChange={set('title')} />}</Field>
          <Field label="Description">{(p) => <Textarea {...p} required rows={6} minLength={10} maxLength={10000} value={form.description} onChange={set('description')} />}</Field>
        </>}
        {permissions.canTriage && <>
          <div className="grid grid-cols-2 gap-4">
            <Field label="Category">{(p) => <Select {...p} value={form.category} onChange={set('category')}><Options values={CATEGORIES} /></Select>}</Field>
            <Field label="Priority">{(p) => <Select {...p} value={form.priority} onChange={set('priority')}><Options values={PRIORITIES} /></Select>}</Field>
          </div>
          <Field label="Support team" hint="Changing the priority recalculates the SLA targets.">{(p) => <Select {...p} value={form.supportTeam} onChange={set('supportTeam')}><Options values={TEAMS} /></Select>}</Field>
        </>}
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={save.isPending}>Save</Button></div>
      </form>
    </Modal>
  )
}

function Duplicates({ detail }: { detail: TicketDetail }) {
  const { id } = detail.ticket
  const query = useQuery({ queryKey: ['duplicates', id], queryFn: () => api.get<DuplicateResult>(`/tickets/${id}/duplicates`) })
  const link = useAction((duplicateOfId: string | null) => api.put(`/tickets/${id}/duplicate-of`, { duplicateOfId }), { refresh: REFRESH, success: 'Link updated' })
  const canLink = detail.permissions.staff && detail.permissions.canTriage
  return (
    <Card title="Possible duplicates" flush>
      {detail.duplicateOf && (
        <div className="flex items-center justify-between gap-3 border-b bg-info-soft px-4 py-3 text-info">
          <p>Marked as duplicate of <Link className="font-medium underline" to={`/tickets/${detail.duplicateOf.id}`}>{detail.duplicateOf.reference}</Link></p>
          {canLink && <Button small variant="secondary" busy={link.isPending} onClick={() => link.mutate(null)}>Unlink</Button>}
        </div>
      )}
      <QueryView query={query} rows={2}>
        {(result) => <DuplicateList result={result} action={(c) => canLink && c.ticketId && c.ticketId !== detail.duplicateOf?.id &&
          <Button small variant="secondary" busy={link.isPending && link.variables === c.ticketId} onClick={() => link.mutate(c.ticketId)}>Mark as duplicate</Button>} />}
      </QueryView>
    </Card>
  )
}

const Row = ({ name, children }: { name: string; children: React.ReactNode }) => (
  <div className="flex items-center justify-between gap-4 py-1.5"><dt className="text-muted">{name}</dt><dd className="text-right">{children}</dd></div>
)

function Details({ detail }: { detail: TicketDetail }) {
  const t = detail.ticket
  const finished = t.status === 'RESOLVED' || t.status === 'CLOSED'
  return (
    <Card title="Details">
      <dl className="-my-1.5">
        <Row name="Requester">{t.requester.fullName}</Row>
        <Row name="Department">{t.department?.name ?? '–'}</Row>
        <Row name="Assignee">{t.assignee?.fullName ?? 'Unassigned'}</Row>
        <Row name="Category">{label(t.category)}</Row>
        <Row name="Support team">{label(t.supportTeam)}</Row>
        <Row name="Created"><span title={formatDateTime(t.createdAt)}>{timeAgo(t.createdAt)}</span></Row>
        <Row name="Service level"><SlaBadge state={t.sla.state} /></Row>
        <Row name="First response">{t.sla.firstRespondedAt ? <>{formatDateTime(t.sla.firstRespondedAt)}{t.sla.responseBreached && <span className="text-bad"> (late)</span>}</> : capitalise(dueText(t.sla.responseDueAt))}</Row>
        <Row name="Resolution">{finished && detail.resolvedAt ? <>{formatDateTime(detail.resolvedAt)}{t.sla.resolutionBreached && <span className="text-bad"> (late)</span>}</> : t.status === 'WAITING_FOR_USER' ? 'Clock paused' : capitalise(dueText(t.sla.resolutionDueAt))}</Row>
        {t.sla.escalationLevel > 0 && detail.permissions.staff && <Row name="Escalation level">{t.sla.escalationLevel}</Row>}
      </dl>
    </Card>
  )
}

export function TicketDetailPage() {
  const { id = '' } = useParams()
  const [tab, setTab] = useState<'conversation' | 'files' | 'activity'>('conversation')
  const [editing, setEditing] = useState(false)
  const query = useQuery({ queryKey: ['ticket', id], queryFn: () => api.get<TicketDetail>(`/tickets/${id}`) })
  return (
    <QueryView query={query} rows={8}>
      {(detail) => (
        <>
          <div className="mb-6 space-y-3">
            <p className="text-muted"><Link to="/tickets" className="hover:underline">Tickets</Link> / {detail.ticket.reference}</p>
            <div className="flex flex-wrap items-start justify-between gap-4">
              <div className="min-w-0 space-y-2">
                <h1 className="text-2xl font-semibold tracking-tight break-words">{detail.ticket.title}</h1>
                <p className="flex gap-2"><StatusBadge status={detail.ticket.status} /><PriorityBadge priority={detail.ticket.priority} /></p>
              </div>
              <StatusActions detail={detail} />
            </div>
          </div>
          <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_23rem]">
            <div className="min-w-0 space-y-6">
              <Card title="Description" action={(detail.permissions.canEdit || detail.permissions.canTriage) && <Button small variant="ghost" icon={Pencil} onClick={() => setEditing(true)}>Edit</Button>}>
                <p className="leading-relaxed break-words whitespace-pre-line">{detail.description}</p>
              </Card>
              {detail.resolutionNotes && (
                <Card title={detail.resolvedAt ? 'Resolution' : 'Resolution draft'}><p className="leading-relaxed break-words whitespace-pre-line">{detail.resolutionNotes}</p></Card>
              )}
              <Card flush>
                <Tabs value={tab} onChange={setTab} tabs={[{ value: 'conversation', label: 'Conversation' }, { value: 'files', label: 'Files' }, { value: 'activity', label: 'Activity' }]} />
                {tab === 'conversation' && <Conversation detail={detail} />}
                {tab === 'files' && <Files detail={detail} />}
                {tab === 'activity' && <Activity id={id} />}
              </Card>
            </div>
            <div className="min-w-0 space-y-6">
              <Details detail={detail} />
              {detail.permissions.staff && <AiPanel detail={detail} />}
              <Duplicates detail={detail} />
            </div>
          </div>
          {editing && <EditDialog detail={detail} onClose={() => setEditing(false)} />}
        </>
      )}
    </QueryView>
  )
}
