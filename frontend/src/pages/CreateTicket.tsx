import { useQuery } from '@tanstack/react-query'
import { Paperclip, X } from 'lucide-react'
import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { toast } from 'sonner'
import { api, errorMessage, fieldErrors } from '../api/client'
import { PRIORITIES, type CategoryConfig, type DuplicateResult, type TicketDetail } from '../api/types'
import { DuplicateList } from '../components/Duplicates'
import { Button, Card, Field, Input, Options, PageHeader, QueryView, Select, Textarea } from '../components/ui'
import { useAction, useDebounced } from '../lib/hooks'

const ACCEPT = '.png,.jpg,.jpeg,.gif,.pdf,.txt,.log,.csv,.docx,.xlsx'

export function CreateTicketPage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({ title: '', description: '', category: '', priority: '' })
  const [files, setFiles] = useState<File[]>([])
  const categories = useQuery({ queryKey: ['categories'], queryFn: () => api.get<CategoryConfig[]>('/categories') })

  const draft = useDebounced({ title: form.title.trim(), description: form.description.trim() }, 800)
  const enough = draft.title.length >= 5 && draft.description.length >= 10
  const duplicates = useQuery({
    queryKey: ['duplicate-check', draft], enabled: enough,
    queryFn: () => api.post<DuplicateResult>('/tickets/duplicates/check', draft),
  })

  const create = useAction(
    async () => {
      const created = await api.post<TicketDetail>('/tickets', { ...form, category: form.category || null, priority: form.priority || null })
      // The ticket exists from here on; a refused file must not look like a failed report.
      for (const file of files) {
        const body = new FormData()
        body.append('file', file)
        await api.post(`/tickets/${created.ticket.id}/attachments`, body).catch((e: unknown) => toast.error(`${file.name}: ${errorMessage(e)}`))
      }
      return created
    },
    { refresh: ['tickets', 'dashboard'], onSuccess: (t) => { toast.success(`${t.ticket.reference} was created`); void navigate(`/tickets/${t.ticket.id}`) } },
  )
  const errors = fieldErrors(create.error)

  return (
    <>
      <PageHeader title="New ticket" description="Describe the problem in your own words. If you are unsure about category or priority, leave them open and support will decide." />
      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]">
        <Card>
          <form className="space-y-5" onSubmit={(e) => { e.preventDefault(); create.mutate() }}>
            <Field label="Title" error={errors.title}>
              {(p) => <Input {...p} required autoFocus minLength={5} maxLength={200} placeholder="VPN disconnects every few minutes" value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />}
            </Field>
            <Field label="What happened?" error={errors.description} hint="Include error messages, since when, and who else is affected. Never include passwords.">
              {(p) => <Textarea {...p} required rows={8} minLength={10} maxLength={10000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />}
            </Field>
            <div className="grid gap-5 sm:grid-cols-2">
              <Field label="Category">
                {(p) => (
                  <Select {...p} value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })}>
                    <option value="">Not sure</option>
                    {categories.data?.filter((c) => c.active).map((c) => <option key={c.code} value={c.code}>{c.displayName}</option>)}
                  </Select>
                )}
              </Field>
              <Field label="Priority">
                {(p) => <Select {...p} value={form.priority} onChange={(e) => setForm({ ...form, priority: e.target.value })}><Options all="Not sure" values={PRIORITIES} /></Select>}
              </Field>
            </div>
            <div className="space-y-2">
              <label className="inline-flex cursor-pointer items-center gap-2 rounded-md border px-3 py-2 font-medium focus-within:outline-2 focus-within:outline-accent hover:bg-raised">
                <Paperclip size={16} aria-hidden />Add files
                <input type="file" multiple accept={ACCEPT} className="sr-only" onChange={(e) => { setFiles([...files, ...(e.target.files ?? [])].slice(0, 10)); e.target.value = '' }} />
              </label>
              {files.map((file, i) => (
                <p key={i} className="flex items-center gap-2 text-muted">
                  {file.name}
                  <button type="button" aria-label={`Remove ${file.name}`} onClick={() => setFiles(files.filter((_, n) => n !== i))}><X size={14} aria-hidden /></button>
                </p>
              ))}
            </div>
            <div className="flex justify-end"><Button type="submit" busy={create.isPending}>Create ticket</Button></div>
          </form>
        </Card>
        <Card title="Similar open tickets" flush>
          {enough
            ? <QueryView query={duplicates} rows={3}>{(result) => <DuplicateList result={result} />}</QueryView>
            : <p className="p-4 text-muted">As you type, tickets about the same problem appear here.</p>}
        </Card>
      </div>
    </>
  )
}
