import { useQuery } from '@tanstack/react-query'
import { BookOpen, Lock, RefreshCw, Trash2, Upload } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api } from '../api/client'
import { CATEGORIES, type KnowledgeDoc } from '../api/types'
import { Badge, Button, Card, Confirm, Empty, Field, IconButton, Input, Modal, Options, PageHeader, QueryView, Select, Table, type Tone } from '../components/ui'
import { useAuth } from '../lib/auth'
import { formatBytes, label, timeAgo } from '../lib/format'
import { useAction } from '../lib/hooks'

const statusTone: Record<KnowledgeDoc['status'], Tone> = { PENDING: 'info', PROCESSING: 'info', INDEXED: 'good', FAILED: 'bad' }

function UploadDialog({ onClose }: { onClose: () => void }) {
  const [file, setFile] = useState<File | null>(null)
  const [form, setForm] = useState({ title: '', category: 'OTHER', audience: 'EVERYONE' })
  const upload = useAction(() => {
    const body = new FormData()
    body.append('file', file!)
    Object.entries(form).forEach(([key, value]) => body.append(key, value))
    return api.post('/knowledge/documents', body)
  }, { refresh: ['documents'], onSuccess: onClose, success: 'Document uploaded. Indexing has started.' })
  return (
    <Modal title="Upload document" onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); upload.mutate() }}>
        <Field label="File" hint="PDF, TXT or Markdown, up to 10 MB. Scanned PDFs without text cannot be indexed.">
          {(p) => (
            <Input {...p} type="file" required accept=".pdf,.txt,.md,.markdown" className="py-1.5"
              onChange={(e) => {
                const chosen = e.target.files?.[0] ?? null
                setFile(chosen)
                if (chosen && !form.title) setForm({ ...form, title: chosen.name.replace(/\.[^.]+$/, '').replace(/[-_]+/g, ' ') })
              }} />
          )}
        </Field>
        <Field label="Title">{(p) => <Input {...p} required maxLength={200} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />}</Field>
        <div className="grid grid-cols-2 gap-4">
          <Field label="Topic">{(p) => <Select {...p} value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })}><Options values={CATEGORIES} /></Select>}</Field>
          <Field label="Audience" hint="Support-only documents are never used in answers to employees.">
            {(p) => <Select {...p} value={form.audience} onChange={(e) => setForm({ ...form, audience: e.target.value })}><option value="EVERYONE">Everyone</option><option value="SUPPORT_ONLY">Support only</option></Select>}
          </Field>
        </div>
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={upload.isPending} disabled={!file}>Upload</Button></div>
      </form>
    </Modal>
  )
}

export function KnowledgePage() {
  const { isAdmin, isStaff } = useAuth()
  const [dialog, setDialog] = useState<'upload' | KnowledgeDoc | null>(null)
  const query = useQuery({
    queryKey: ['documents'], queryFn: () => api.get<KnowledgeDoc[]>('/knowledge/documents'),
    refetchInterval: (q) => (q.state.data?.some((d) => d.status === 'PENDING' || d.status === 'PROCESSING') ? 2000 : false),
  })
  const reindex = useAction((id: string) => api.post(`/knowledge/documents/${id}/reindex`), { refresh: ['documents'], success: 'Indexing has started' })
  const remove = useAction((id: string) => api.delete(`/knowledge/documents/${id}`), { refresh: ['documents'], onSuccess: () => setDialog(null), success: 'Document deleted' })
  return (
    <>
      <PageHeader title="Knowledge base" description="The documents behind the assistant and the resolution suggestions.">
        {isAdmin && <Button icon={Upload} onClick={() => setDialog('upload')}>Upload document</Button>}
      </PageHeader>
      <Card flush>
        <QueryView query={query} rows={6}>
          {(docs) => docs.length === 0 ? <Empty icon={BookOpen} title="No documents yet">{isAdmin && 'Upload a guide to give the assistant something to work with.'}</Empty> : (
            <Table head={['Document', 'Topic', ...(isStaff ? ['Audience', 'Index', 'Passages'] : []), 'Size', 'Added', ...(isAdmin ? [''] : [])]}>
              {docs.map((d) => (
                <tr key={d.id}>
                  <td className="w-full min-w-56"><Link to={`/knowledge/${d.id}`} className="font-medium hover:underline">{d.title}</Link><p className="text-xs text-muted">{d.fileName}</p></td>
                  <td className="text-muted">{label(d.category)}</td>
                  {isStaff && <>
                    <td className="whitespace-nowrap">{d.audience === 'SUPPORT_ONLY' ? <Badge tone="warn" icon={Lock}>Support only</Badge> : <span className="text-muted">Everyone</span>}</td>
                    <td title={d.errorMessage ?? undefined}><Badge tone={statusTone[d.status]}>{label(d.status)}</Badge></td>
                    <td className="tabular-nums">{d.chunkCount}</td>
                  </>}
                  <td className="whitespace-nowrap text-muted">{formatBytes(d.sizeBytes)}</td>
                  <td className="whitespace-nowrap text-muted">{timeAgo(d.createdAt)}</td>
                  {isAdmin && <td className="whitespace-nowrap">
                    <IconButton icon={RefreshCw} title={`Index ${d.title} again`} onClick={() => reindex.mutate(d.id)} />
                    <IconButton icon={Trash2} title={`Delete ${d.title}`} onClick={() => setDialog(d)} />
                  </td>}
                </tr>
              ))}
            </Table>
          )}
        </QueryView>
      </Card>
      {dialog === 'upload' && <UploadDialog onClose={() => setDialog(null)} />}
      {dialog && dialog !== 'upload' && (
        <Confirm title="Delete document" action="Delete" busy={remove.isPending} onClose={() => setDialog(null)} onConfirm={() => remove.mutate(dialog.id)}>
          “{dialog.title}” and its {dialog.chunkCount} indexed passages will be removed. The assistant will no longer use it.
        </Confirm>
      )}
    </>
  )
}

export function KnowledgeDocumentPage() {
  const { id } = useParams()
  const query = useQuery({ queryKey: ['documents', id], queryFn: () => api.get<{ document: KnowledgeDoc; content: string }>(`/knowledge/documents/${id}`) })
  return (
    <QueryView query={query} rows={10}>
      {({ document, content }) => (
        <>
          <p className="mb-3 text-muted"><Link to="/knowledge" className="hover:underline">Knowledge base</Link> / {label(document.category)}</p>
          <PageHeader title={document.title} />
          <Card><DocumentText text={content.replace(/^# .*\n+/, '')} /></Card>
        </>
      )}
    </QueryView>
  )
}

const Inline = ({ text }: { text: string }) =>
  text.split(/`([^`]+)`/).map((part, i) => (i % 2 ? <code key={i} className="rounded bg-raised px-1 text-[0.9em]">{part}</code> : part))

/** Headings, list items and inline code only. Rendering as React text means document content can never inject HTML. */
const DocumentText = ({ text }: { text: string }) => (
  <div className="max-w-prose leading-relaxed">
    {text.split('\n').map((line, i) => {
      const heading = /^#{1,6}\s+(.*)/.exec(line)
      if (heading) return <h2 key={i} className="mt-6 mb-2 text-base font-semibold first:mt-0">{heading[1]}</h2>
      const item = /^\s*(\d+[.)]|[-*])\s+(.*)/.exec(line)
      if (item) return <p key={i} className="flex gap-2 py-0.5"><span className="w-5 shrink-0 text-muted tabular-nums">{/\d/.test(item[1]!) ? item[1] : '•'}</span><span><Inline text={item[2]!} /></span></p>
      return line.trim() ? <p key={i} className="my-1"><Inline text={line} /></p> : <div key={i} className="h-2" />
    })}
  </div>
)
