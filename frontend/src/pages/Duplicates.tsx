import { useQuery } from '@tanstack/react-query'
import { CopyCheck, Search } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client'
import type { DuplicatePairs, DuplicateResult } from '../api/types'
import { Candidate, DuplicateList, modeText } from '../components/Duplicates'
import { Badge, Button, Card, Empty, Field, Input, PageHeader, QueryView, Textarea } from '../components/ui'
import { useAuth } from '../lib/auth'
import { percent } from '../lib/format'
import { useAction } from '../lib/hooks'

function Pairs() {
  const query = useQuery({ queryKey: ['duplicates', 'pairs'], queryFn: () => api.get<DuplicatePairs>('/tickets/duplicates/pairs') })
  return (
    <Card title="Open tickets that look alike" flush>
      <QueryView query={query}>
        {(data) => (
          <>
            {data.pairs.length === 0 ? <Empty icon={CopyCheck} title="No look-alikes among open tickets" /> : (
              <ul className="divide-y">
                {data.pairs.map((p) => (
                  <li key={p.first.reference + p.second.reference} className="grid items-center gap-3 px-4 py-3 sm:grid-cols-[1fr_6rem_1fr]">
                    <Candidate c={p.first} />
                    <p className="sm:text-center"><span className="block text-lg font-semibold">{percent(p.similarity)}</span>{p.linked ? <Badge tone="good">Linked</Badge> : <span className="text-xs text-muted">similar</span>}</p>
                    <Candidate c={p.second} />
                  </li>
                ))}
              </ul>
            )}
            <p className="border-t px-4 py-2 text-xs text-muted">{modeText(data.searchMode)}. Shown from {percent(data.threshold)} similarity. Open a ticket to mark it as a duplicate.</p>
          </>
        )}
      </QueryView>
    </Card>
  )
}

export function DuplicatesPage() {
  const { isStaff } = useAuth()
  const [form, setForm] = useState({ title: '', description: '' })
  const check = useAction(() => api.post<DuplicateResult>('/tickets/duplicates/check', form))
  return (
    <>
      <PageHeader title="Duplicates" description="Finds open tickets about the same problem. Tickets are never merged automatically." />
      <div className="space-y-6">
        {isStaff && <Pairs />}
        <div className="grid items-start gap-6 lg:grid-cols-2">
          <Card title="Check a description">
            <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); check.mutate() }}>
              <Field label="Title">{(p) => <Input {...p} required maxLength={200} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />}</Field>
              <Field label="Description">{(p) => <Textarea {...p} required rows={5} maxLength={10000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />}</Field>
              <Button type="submit" icon={Search} busy={check.isPending}>Find similar tickets</Button>
            </form>
          </Card>
          {check.data && <Card title="Similar open tickets" flush><DuplicateList result={check.data} /></Card>}
        </div>
      </div>
    </>
  )
}
