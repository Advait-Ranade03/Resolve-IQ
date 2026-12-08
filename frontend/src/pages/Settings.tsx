import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Pencil } from 'lucide-react'
import { useState } from 'react'
import { api, fieldErrors } from '../api/client'
import { TEAMS, type AiStatus, type AuditLog, type CategoryConfig, type Page, type Setting, type User } from '../api/types'
import { Badge, Button, Card, Field, Input, Modal, Options, PageHeader, Pagination, QueryView, Select, Table, Tabs } from '../components/ui'
import { useAuth, useUser } from '../lib/auth'
import { formatDateTime, label } from '../lib/format'
import { useAction } from '../lib/hooks'

function Profile() {
  const user = useUser()
  const { setUser, signOut } = useAuth()
  const [profile, setProfile] = useState({ fullName: user.fullName, jobTitle: user.jobTitle ?? '' })
  const [password, setPassword] = useState({ currentPassword: '', newPassword: '' })
  const save = useAction(() => api.put<User>('/auth/me', profile), { onSuccess: setUser, success: 'Profile saved' })
  const change = useAction(() => api.post('/auth/change-password', password), { success: 'Password changed. Please sign in again.', onSuccess: () => void signOut() })
  return (
    <div className="grid items-start gap-6 lg:grid-cols-2">
      <Card title="Profile">
        <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
          <Field label="Email">{(p) => <Input {...p} disabled value={user.email} />}</Field>
          <Field label="Full name">{(p) => <Input {...p} required maxLength={120} value={profile.fullName} onChange={(e) => setProfile({ ...profile, fullName: e.target.value })} />}</Field>
          <Field label="Job title">{(p) => <Input {...p} maxLength={120} value={profile.jobTitle} onChange={(e) => setProfile({ ...profile, jobTitle: e.target.value })} />}</Field>
          <Button type="submit" busy={save.isPending}>Save profile</Button>
        </form>
      </Card>
      <Card title="Password">
        <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); change.mutate() }}>
          <Field label="Current password">{(p) => <Input {...p} type="password" required autoComplete="current-password" value={password.currentPassword} onChange={(e) => setPassword({ ...password, currentPassword: e.target.value })} />}</Field>
          <Field label="New password" error={fieldErrors(change.error).newPassword} hint="At least 8 characters with a letter and a digit. You will be signed out everywhere.">
            {(p) => <Input {...p} type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={password.newPassword} onChange={(e) => setPassword({ ...password, newPassword: e.target.value })} />}
          </Field>
          <Button type="submit" busy={change.isPending}>Change password</Button>
        </form>
      </Card>
    </div>
  )
}

const settingText: Record<string, [string, string]> = {
  'duplicate.semantic-threshold': ['Duplicates, by meaning', 'Minimum similarity while the embedding model is available'],
  'duplicate.lexical-threshold': ['Duplicates, by keywords', 'Minimum similarity while the model is offline'],
  'rag.semantic-threshold': ['Knowledge search, by meaning', 'Passages below this are ignored and the assistant says it does not know'],
  'rag.lexical-threshold': ['Knowledge search, by keywords', 'The same limit while the model is offline'],
  'sla.warning-percent': ['SLA warning', 'Percentage of the target time after which a ticket is at risk'],
}

function SettingRow({ setting }: { setting: Setting }) {
  const [value, setValue] = useState(setting.value)
  const save = useAction(() => api.put(`/settings/${setting.key}`, { value }), { refresh: ['settings'], success: 'Setting saved' })
  const [name, hint] = settingText[setting.key] ?? [setting.key, '']
  return (
    <form className="flex flex-wrap items-end gap-3" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
      <div className="min-w-64 flex-1"><Field label={name} hint={`${hint}. Default ${setting.defaultValue}.`}>{(p) => <Input {...p} type="number" required step="any" min={setting.min} max={setting.max} value={value} onChange={(e) => setValue(e.target.value)} />}</Field></div>
      <Button type="submit" variant="secondary" className="mb-5.5" busy={save.isPending} disabled={value === setting.value}>Save</Button>
    </form>
  )
}

function Intelligence() {
  const settings = useQuery({ queryKey: ['settings'], queryFn: () => api.get<Setting[]>('/settings') })
  const status = useQuery({ queryKey: ['ai-status'], queryFn: () => api.get<AiStatus>('/ai/status') })
  const state = (ok: boolean) => <Badge tone={ok ? 'good' : 'warn'}>{ok ? 'Available' : 'Not available'}</Badge>
  return (
    <div className="grid items-start gap-6 lg:grid-cols-2">
      <Card title="Thresholds"><QueryView query={settings}>{(list) => <div className="space-y-5">{list.map((s) => <SettingRow key={s.key + s.value} setting={s} />)}</div>}</QueryView></Card>
      <Card title="Models">
        <QueryView query={status}>
          {(s) => (
            <div className="space-y-3">
              <p>{s.message}</p>
              <p className="flex items-center justify-between gap-3"><span><span className="text-muted">Language model</span><br />{s.chatModel}</span>{state(s.chatAvailable)}</p>
              {s.embeddingModel && <p className="flex items-center justify-between gap-3"><span><span className="text-muted">Embedding model</span><br />{s.embeddingModel}</span>{state(s.embeddingAvailable)}</p>}
              <p className="text-xs text-muted">Provider and models are set with environment variables. See SETUP_GUIDE.md.</p>
            </div>
          )}
        </QueryView>
      </Card>
    </div>
  )
}

function CategoryDialog({ category, onClose }: { category: CategoryConfig; onClose: () => void }) {
  const [form, setForm] = useState({ displayName: category.displayName, description: category.description ?? '', defaultTeam: category.defaultTeam, active: category.active })
  const save = useAction(() => api.put(`/categories/${category.code}`, form), { refresh: ['categories'], onSuccess: onClose, success: 'Category saved' })
  return (
    <Modal title={`Edit ${label(category.code)}`} onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        <Field label="Display name">{(p) => <Input {...p} required maxLength={80} value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} />}</Field>
        <Field label="Description">{(p) => <Input {...p} maxLength={300} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />}</Field>
        <Field label="Default support team">{(p) => <Select {...p} value={form.defaultTeam} onChange={(e) => setForm({ ...form, defaultTeam: e.target.value as CategoryConfig['defaultTeam'] })}><Options values={TEAMS} /></Select>}</Field>
        <label className="flex items-center gap-2"><input type="checkbox" className="accent-accent" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />Offered for new tickets</label>
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={save.isPending}>Save</Button></div>
      </form>
    </Modal>
  )
}

function Categories() {
  const [editing, setEditing] = useState<CategoryConfig | null>(null)
  const query = useQuery({ queryKey: ['categories'], queryFn: () => api.get<CategoryConfig[]>('/categories') })
  return (
    <Card flush>
      <QueryView query={query}>
        {(list) => (
          <Table head={['Category', 'Default team', 'Status', '']}>
            {list.map((c) => (
              <tr key={c.code}>
                <td className="w-full"><p className="font-medium">{c.displayName}</p><p className="text-xs text-muted">{c.description}</p></td>
                <td className="whitespace-nowrap text-muted">{label(c.defaultTeam)}</td><td>{c.active ? <Badge tone="good">Active</Badge> : <Badge>Inactive</Badge>}</td>
                <td><Button small variant="ghost" icon={Pencil} onClick={() => setEditing(c)}>Edit</Button></td>
              </tr>
            ))}
          </Table>
        )}
      </QueryView>
      {editing && <CategoryDialog category={editing} onClose={() => setEditing(null)} />}
    </Card>
  )
}

function Audit() {
  const [page, setPage] = useState(0)
  const query = useQuery({ queryKey: ['audit', page], queryFn: () => api.get<Page<AuditLog>>('/audit-logs', { page }), placeholderData: keepPreviousData })
  return (
    <Card flush>
      <QueryView query={query}>
        {(data) => (
          <>
            <Table head={['Time', 'Who', 'Action', 'Details']}>
              {data.items.map((a) => <tr key={a.id}><td className="whitespace-nowrap text-muted">{formatDateTime(a.createdAt)}</td><td className="whitespace-nowrap">{a.actorEmail ?? 'System'}</td><td className="whitespace-nowrap">{label(a.action)}</td><td className="w-full text-muted">{a.details}</td></tr>)}
            </Table>
            <Pagination {...data} onChange={setPage} />
          </>
        )}
      </QueryView>
    </Card>
  )
}

const views = { profile: Profile, categories: Categories, intelligence: Intelligence, audit: Audit }

export function SettingsPage() {
  const { isAdmin } = useAuth()
  const [tab, setTab] = useState<keyof typeof views>('profile')
  const View = views[tab]
  return (
    <>
      <PageHeader title="Settings" />
      {isAdmin && <div className="mb-6"><Tabs value={tab} onChange={setTab} tabs={[{ value: 'profile', label: 'Profile' }, { value: 'categories', label: 'Categories' }, { value: 'intelligence', label: 'AI and thresholds' }, { value: 'audit', label: 'Audit log' }]} /></div>}
      <View />
    </>
  )
}
