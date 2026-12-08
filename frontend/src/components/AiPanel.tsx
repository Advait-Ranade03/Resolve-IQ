import { useQuery } from '@tanstack/react-query'
import { Check, Pencil, RefreshCw, Sparkles, X } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client'
import { CATEGORIES, PRIORITIES, TEAMS, type Decision, type Recommendation, type TicketDetail } from '../api/types'
import { formatMinutes, label, percent, timeAgo } from '../lib/format'
import { useAction } from '../lib/hooks'
import { PriorityBadge, SourceList } from './ticket'
import { Badge, Button, Card, Field, Loading, Modal, Options, QueryView, Select, Textarea, type Tone } from './ui'

export const isRunning = (r: Recommendation) => r.status === 'PENDING' || r.status === 'PROCESSING'

const decisionTone: Record<Decision, Tone> = { PENDING: 'info', ACCEPTED: 'good', EDITED: 'accent', REJECTED: 'neutral' }
export const DecisionBadge = ({ decision }: { decision: Decision }) => (
  <Badge tone={decisionTone[decision]}>{decision === 'PENDING' ? 'Needs review' : label(decision)}</Badge>
)

/** Says plainly which engine produced a suggestion, so nobody overestimates the rule-based one. */
export const Origin = ({ r }: { r: Recommendation }) => (
  <p className="text-xs text-muted">
    {r.provider === 'rule-based' ? 'Rule-based engine' : r.model}
    {r.status === 'FALLBACK' && ' (language model unavailable)'} · confidence {percent(r.confidence)}
    {r.latencyMs !== null && r.latencyMs > 100 && ` · ${r.latencyMs < 60000 ? `${(r.latencyMs / 1000).toFixed(1)} s` : formatMinutes(r.latencyMs / 60000)}`} · {timeAgo(r.createdAt)}
  </p>
)

const List = ({ title, items, ordered }: { title: string; items: string[]; ordered?: boolean }) => {
  if (items.length === 0) return null
  const Tag = ordered ? 'ol' : 'ul'
  return (
    <div>
      <h3 className="mb-1 font-medium">{title}</h3>
      <Tag className={`${ordered ? 'list-decimal' : 'list-disc'} space-y-1 pl-5 text-muted marker:text-muted`}>{items.map((s) => <li key={s}>{s}</li>)}</Tag>
    </div>
  )
}

function EditDialog({ r, onClose, onSubmit, busy }: { r: Recommendation; onClose: () => void; onSubmit: (body: object) => void; busy: boolean }) {
  const [form, setForm] = useState({
    category: r.category ?? 'OTHER', priority: r.priority ?? 'MEDIUM', supportTeam: r.supportTeam ?? 'SERVICE_DESK',
    editedResolution: r.recommendedResolution ?? '', comment: '',
  })
  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })
  return (
    <Modal title="Edit suggestion" onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); onSubmit({ ...form, decision: 'EDITED' }) }}>
        {r.type === 'TRIAGE' ? (
          <>
            <Field label="Category">{(p) => <Select {...p} value={form.category} onChange={set('category')}><Options values={CATEGORIES} /></Select>}</Field>
            <Field label="Priority">{(p) => <Select {...p} value={form.priority} onChange={set('priority')}><Options values={PRIORITIES} /></Select>}</Field>
            <Field label="Support team">{(p) => <Select {...p} value={form.supportTeam} onChange={set('supportTeam')}><Options values={TEAMS} /></Select>}</Field>
          </>
        ) : (
          <Field label="Resolution" hint="Saved as a draft. The ticket stays open until you resolve it.">{(p) => <Textarea {...p} required rows={7} value={form.editedResolution} onChange={set('editedResolution')} />}</Field>
        )}
        <Field label="What was wrong? (optional)">{(p) => <Textarea {...p} rows={2} maxLength={1000} value={form.comment} onChange={set('comment')} />}</Field>
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={busy}>Apply my version</Button></div>
      </form>
    </Modal>
  )
}

function Suggestion({ r, canDecide }: { r: Recommendation; canDecide: boolean }) {
  const [editing, setEditing] = useState(false)
  const decide = useAction((body: object) => api.post(`/recommendations/${r.id}/decision`, body), {
    refresh: ['ticket', 'tickets', 'recommendations', 'analyses'], onSuccess: () => setEditing(false), success: 'Decision recorded',
  })
  if (isRunning(r)) return <div><p className="px-4 pt-4 text-muted">Analysing the ticket. A local model can take a minute.</p><Loading rows={3} /></div>
  if (r.status === 'FAILED') return <p className="p-4 text-bad">{r.errorMessage}</p>
  return (
    <div className="space-y-4 p-4">
      <p>{r.summary}</p>
      {r.type === 'TRIAGE' && (
        <dl className="grid grid-cols-2 gap-x-4 gap-y-3 [&_dt]:text-xs [&_dt]:text-muted">
          <div><dt>Category</dt><dd className="font-medium">{label(r.category)}</dd></div>
          <div><dt>Priority</dt><dd>{r.priority && <PriorityBadge priority={r.priority} />}</dd></div>
          <div><dt>Severity</dt><dd className="font-medium">{label(r.severity)}</dd></div>
          <div><dt>Support team</dt><dd className="font-medium">{label(r.supportTeam)}</dd></div>
        </dl>
      )}
      <List title="Possible causes" items={r.possibleCauses} />
      <List title="Steps to try" items={r.troubleshootingSteps} ordered />
      {r.recommendedResolution && <div><h3 className="mb-1 font-medium">Recommended resolution</h3><p className="whitespace-pre-line text-muted">{r.recommendedResolution}</p></div>}
      {r.reasoning && <div><h3 className="mb-1 font-medium">Why</h3><p className="text-muted">{r.reasoning}</p></div>}
      {r.sources.length > 0 && <div><h3 className="mb-2 font-medium">Sources</h3><SourceList sources={r.sources} /></div>}
      {r.keywords.length > 0 && <p className="flex flex-wrap gap-1">{r.keywords.map((k) => <Badge key={k}>{k}</Badge>)}</p>}
      <Origin r={r} />
      {r.decision === 'PENDING' ? canDecide && (
        <div className="flex flex-wrap gap-2 border-t pt-4">
          <Button small icon={Check} busy={decide.isPending} onClick={() => decide.mutate({ decision: 'ACCEPTED' })}>Accept</Button>
          <Button small icon={Pencil} variant="secondary" onClick={() => setEditing(true)}>Edit</Button>
          <Button small icon={X} variant="ghost" disabled={decide.isPending} onClick={() => decide.mutate({ decision: 'REJECTED' })}>Reject</Button>
        </div>
      ) : r.feedback.map((f) => (
        <p key={f.createdAt} className="border-t pt-3 text-muted">
          <DecisionBadge decision={f.decision} /> by {f.userName}, {timeAgo(f.createdAt)}
          {f.editedContent && <span className="mt-1 block whitespace-pre-line">{f.editedContent}</span>}
          {f.comment && <span className="mt-1 block">“{f.comment}”</span>}
        </p>
      ))}
      {editing && <EditDialog r={r} busy={decide.isPending} onClose={() => setEditing(false)} onSubmit={(body) => decide.mutate(body)} />}
    </div>
  )
}

export function AiPanel({ detail }: { detail: TicketDetail }) {
  const { id } = detail.ticket
  const canDecide = detail.permissions.canTriage
  const query = useQuery({
    queryKey: ['recommendations', id],
    queryFn: () => api.get<Recommendation[]>(`/tickets/${id}/recommendations`),
    refetchInterval: (q) => (q.state.data?.some(isRunning) ? 2000 : false),
  })
  const request = useAction((type: Recommendation['type']) => api.post(`/tickets/${id}/recommendations?type=${type}`), { refresh: ['recommendations'] })

  const panel = (type: Recommendation['type'], title: string, start: string, intro: string) => (
    <QueryView query={query} rows={3}>
      {(all) => {
        const [latest, ...older] = all.filter((r) => r.type === type)
        return (
          <Card flush title={<span className="flex items-center gap-2"><Sparkles size={16} className="text-accent-text" aria-hidden />{title}</span>}
            action={latest && !isRunning(latest) && canDecide && <Button small variant="ghost" icon={RefreshCw} busy={request.isPending} onClick={() => request.mutate(type)}>Run again</Button>}>
            {latest ? <Suggestion key={latest.id} r={latest} canDecide={canDecide} /> : (
              <div className="space-y-3 p-4">
                <p className="text-muted">{intro}</p>
                {canDecide && <Button small icon={Sparkles} busy={request.isPending} onClick={() => request.mutate(type)}>{start}</Button>}
              </div>
            )}
            {older.length > 0 && (
              <details className="border-t px-4 py-3">
                <summary className="cursor-pointer text-muted">Earlier suggestions ({older.length})</summary>
                <ul className="mt-2 space-y-2">{older.map((r) => <li key={r.id}><DecisionBadge decision={r.decision} /> {r.summary ?? r.errorMessage}<Origin r={r} /></li>)}</ul>
              </details>
            )}
          </Card>
        )
      }}
    </QueryView>
  )
  return (
    <>
      {panel('RESOLUTION', 'Resolution assistant', 'Suggest a resolution', 'Searches the knowledge base and proposes causes, steps and a resolution with its sources.')}
      {panel('TRIAGE', 'Triage suggestion', 'Analyse ticket', 'Suggests category, priority and team.')}
    </>
  )
}
