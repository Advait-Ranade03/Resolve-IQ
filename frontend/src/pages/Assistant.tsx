import { useQuery } from '@tanstack/react-query'
import { CircleHelp, Send } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api/client'
import { CATEGORIES, type Answer, type Page } from '../api/types'
import { modeText } from '../components/Duplicates'
import { SourceList } from '../components/ticket'
import { Badge, Button, Card, Empty, Loading, Options, PageHeader, QueryView, Select, Textarea } from '../components/ui'
import { percent, timeAgo } from '../lib/format'
import { useAction } from '../lib/hooks'

const EXAMPLES = ['Why does my VPN disconnect every few minutes?', 'How do I move MFA to a new phone?', 'What should I do after clicking a phishing link?']

function AnswerView({ answer }: { answer: Answer }) {
  return (
    <div className="space-y-4">
      <h2 className="text-lg font-semibold">{answer.question}</h2>
      {!answer.grounded && <Badge tone="warn" icon={CircleHelp}>Not in the knowledge base</Badge>}
      <p className="max-w-prose leading-relaxed whitespace-pre-line">{answer.answer}</p>
      {answer.grounded
        ? <div><h3 className="mb-2 font-medium">Sources</h3><SourceList sources={answer.sources} /></div>
        : <Link to="/tickets/new" className="inline-block font-medium text-accent-text hover:underline">Create a ticket</Link>}
      <p className="text-xs text-muted">
        {modeText(answer.searchMode)}{answer.topScore !== null && `, best match ${percent(answer.topScore)}`}
        {answer.provider && ` · ${answer.provider === 'rule-based' ? 'quoted by the rule-based engine' : `written by ${answer.provider}`}`} · {(answer.latencyMs / 1000).toFixed(1)} s
      </p>
    </div>
  )
}

export function AssistantPage() {
  const [question, setQuestion] = useState('')
  const [category, setCategory] = useState('')
  const [shown, setShown] = useState<Answer | null>(null)
  const history = useQuery({ queryKey: ['assistant-history'], queryFn: () => api.get<Page<Answer>>('/knowledge/history') })
  const ask = useAction((q: string) => api.post<Answer>('/knowledge/ask', { question: q, category: category || null }), {
    refresh: ['assistant-history'], onSuccess: (answer) => { setShown(answer); setQuestion('') },
  })
  return (
    <>
      <PageHeader title="Knowledge assistant" description="Answers come only from the company's documentation and always name their sources." />
      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_18rem]">
        <div className="space-y-6">
          <Card>
            <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); ask.mutate(question) }}>
              <Textarea aria-label="Question" required autoFocus rows={3} minLength={3} maxLength={2000} placeholder="What would you like to know?" value={question} onChange={(e) => setQuestion(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) { e.preventDefault(); e.currentTarget.form?.requestSubmit() } }} />
              <div className="flex items-center justify-between gap-3">
                <Select aria-label="Topic" className="w-auto!" value={category} onChange={(e) => setCategory(e.target.value)}><Options all="All topics" values={CATEGORIES} /></Select>
                <Button type="submit" icon={Send} busy={ask.isPending}>Ask</Button>
              </div>
            </form>
          </Card>
          <div aria-live="polite">
            {ask.isPending ? <Card><p className="text-muted">Searching the documentation and writing an answer. A local model can take a minute.</p><Loading rows={3} /></Card>
              : shown ? <Card><AnswerView answer={shown} /></Card>
              : (
                <div className="flex flex-wrap gap-2">
                  {EXAMPLES.map((q) => <button key={q} type="button" onClick={() => ask.mutate(q)} className="rounded-full border bg-surface px-3 py-1.5 text-muted transition hover:border-accent hover:text-ink">{q}</button>)}
                </div>
              )}
          </div>
        </div>
        <Card title="Earlier questions" flush>
          <QueryView query={history}>
            {(page) => page.items.length === 0 ? <Empty icon={CircleHelp} title="No questions yet" /> : (
              <ul className="max-h-[32rem] divide-y overflow-y-auto">
                {page.items.map((a) => (
                  <li key={a.id}><button type="button" className="w-full px-4 py-2.5 text-left hover:bg-raised" onClick={() => setShown(a)}><span className="line-clamp-2">{a.question}</span><span className="text-xs text-muted">{timeAgo(a.createdAt)}{!a.grounded && ' · no answer found'}</span></button></li>
                ))}
              </ul>
            )}
          </QueryView>
        </Card>
      </div>
    </>
  )
}
