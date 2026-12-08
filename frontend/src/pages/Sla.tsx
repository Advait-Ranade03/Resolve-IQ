import { useQuery } from '@tanstack/react-query'
import { CircleCheck, Pencil } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import type { Page, SlaPolicy, Status, TicketSummary } from '../api/types'
import { PriorityBadge, SlaBadge, StatusBadge } from '../components/ticket'
import { Button, Card, Empty, Field, Input, Modal, PageHeader, QueryView, Stat, Table } from '../components/ui'
import { useAuth } from '../lib/auth'
import { dueText, formatMinutes } from '../lib/format'
import { useAction } from '../lib/hooks'

const ACTIVE: Status[] = ['OPEN', 'TRIAGED', 'ASSIGNED', 'IN_PROGRESS', 'WAITING_FOR_USER', 'REOPENED']

function PolicyDialog({ policy, onClose }: { policy: SlaPolicy; onClose: () => void }) {
  const [form, setForm] = useState({ responseMinutes: policy.responseMinutes, resolutionMinutes: policy.resolutionMinutes })
  const save = useAction(() => api.put(`/sla-policies/${policy.priority}`, form), { refresh: ['sla-policies'], onSuccess: onClose, success: 'Targets saved' })
  return (
    <Modal title="Edit targets" onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        <PriorityBadge priority={policy.priority} />
        <Field label="First response (minutes)">{(p) => <Input {...p} type="number" required min={1} max={525600} value={form.responseMinutes} onChange={(e) => setForm({ ...form, responseMinutes: e.target.valueAsNumber })} />}</Field>
        <Field label="Resolution (minutes)" hint="Applies to new and reprioritised tickets. Existing deadlines stay.">
          {(p) => <Input {...p} type="number" required min={form.responseMinutes || 1} max={525600} value={form.resolutionMinutes} onChange={(e) => setForm({ ...form, resolutionMinutes: e.target.valueAsNumber })} />}
        </Field>
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={save.isPending}>Save</Button></div>
      </form>
    </Modal>
  )
}

const nextDeadline = (t: TicketSummary) =>
  !t.sla.firstRespondedAt ? `Response ${dueText(t.sla.responseDueAt)}` : t.status === 'WAITING_FOR_USER' ? 'Clock paused' : `Resolution ${dueText(t.sla.resolutionDueAt)}`

export function SlaPage() {
  const { isAdmin } = useAuth()
  const [editing, setEditing] = useState<SlaPolicy | null>(null)
  const policies = useQuery({ queryKey: ['sla-policies'], queryFn: () => api.get<SlaPolicy[]>('/sla-policies') })
  const tickets = useQuery({
    queryKey: ['tickets', 'sla'], refetchInterval: 60_000,
    queryFn: () => api.get<Page<TicketSummary>>('/tickets', { status: ACTIVE, sort: 'due,asc', size: 100 }),
  })
  return (
    <>
      <PageHeader title="SLA monitoring" description="Open tickets by urgency. Missed targets are escalated to administrators automatically." />
      <QueryView query={tickets} rows={8}>
        {(page) => {
          const by = (state: string) => page.items.filter((t) => t.sla.state === state)
          const rows = [...by('BREACHED'), ...by('AT_RISK'), ...by('ON_TRACK'), ...by('PAUSED')]
          return (
            <div className="space-y-6">
              <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
                <Stat label="Target missed" value={by('BREACHED').length} tone={by('BREACHED').length ? 'bad' : undefined} />
                <Stat label="At risk" value={by('AT_RISK').length} tone={by('AT_RISK').length ? 'warn' : undefined} />
                <Stat label="On track" value={by('ON_TRACK').length} />
                <Stat label="Paused" value={by('PAUSED').length} hint="Waiting for the user" />
              </div>
              <Card title="Open tickets" flush>
                {rows.length === 0 ? <Empty icon={CircleCheck} title="No open tickets" /> : (
                  <Table head={['Ticket', 'SLA', 'Next deadline', 'Priority', 'Status', 'Assignee', 'Escalation']}>
                    {rows.map((t) => (
                      <tr key={t.id} className="relative hover:bg-raised/60">
                        <td className="w-full min-w-56"><Link to={`/tickets/${t.id}`} className="font-medium after:absolute after:inset-0"><span className="mr-2 font-normal text-muted">{t.reference}</span>{t.title}</Link></td>
                        <td><SlaBadge state={t.sla.state} /></td>
                        <td className="whitespace-nowrap">{nextDeadline(t)}</td>
                        <td><PriorityBadge priority={t.priority} /></td>
                        <td><StatusBadge status={t.status} /></td>
                        <td className="whitespace-nowrap text-muted">{t.assignee?.fullName ?? 'Unassigned'}</td>
                        <td className="text-muted">{t.sla.escalationLevel ? `Level ${t.sla.escalationLevel}` : '–'}</td>
                      </tr>
                    ))}
                  </Table>
                )}
                {page.totalItems > page.items.length && <p className="border-t px-4 py-2 text-muted">Showing the {page.items.length} most urgent of {page.totalItems} open tickets.</p>}
              </Card>
            </div>
          )
        }}
      </QueryView>
      <Card title="Targets" flush className="mt-6">
        <QueryView query={policies}>
          {(list) => (
            <Table head={['Priority', 'First response', 'Resolution', ...(isAdmin ? [''] : [])]}>
              {list.map((p) => (
                <tr key={p.priority}>
                  <td><PriorityBadge priority={p.priority} /></td><td>{formatMinutes(p.responseMinutes)}</td><td>{formatMinutes(p.resolutionMinutes)}</td>
                  {isAdmin && <td className="text-right"><Button small variant="ghost" icon={Pencil} onClick={() => setEditing(p)}>Edit</Button></td>}
                </tr>
              ))}
            </Table>
          )}
        </QueryView>
      </Card>
      {editing && <PolicyDialog policy={editing} onClose={() => setEditing(null)} />}
    </>
  )
}
