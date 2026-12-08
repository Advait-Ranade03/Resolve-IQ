import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { Pencil, UserPlus, Users } from 'lucide-react'
import { useState } from 'react'
import { api, fieldErrors } from '../api/client'
import { TEAMS, type Page, type Ref, type Role, type User } from '../api/types'
import { Avatar, Badge, Button, Card, Empty, Field, Input, Modal, Options, PageHeader, Pagination, QueryView, Select, Table } from '../components/ui'
import { roleLabel, useUser } from '../lib/auth'
import { label, timeAgo } from '../lib/format'
import { useAction, useDebounced } from '../lib/hooks'

const roles = Object.entries(roleLabel) as [Role, string][]

function UserDialog({ user, onClose }: { user: User | null; onClose: () => void }) {
  const self = useUser().id === user?.id
  const [form, setForm] = useState({
    fullName: user?.fullName ?? '', email: user?.email ?? '', password: '', jobTitle: user?.jobTitle ?? '', role: user?.role ?? 'EMPLOYEE',
    supportTeam: user?.supportTeam ?? 'SERVICE_DESK', departmentId: user?.department?.id ?? '', active: user?.active ?? true,
  })
  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })
  const info = useQuery({ queryKey: ['registration-info'], queryFn: () => api.get<{ organizationName: string; departments: Ref[] }>('/public/registration-info') })
  const save = useAction(() => {
    const body = { ...form, departmentId: form.departmentId || null }
    return user ? api.put(`/users/${user.id}`, body) : api.post('/users', body)
  }, { refresh: ['users', 'engineers'], onSuccess: onClose, success: user ? 'User updated' : 'User created' })
  const errors = fieldErrors(save.error)
  // An inactive department is not offered any more, but must stay selected for people still in it.
  const departments = info.data?.departments ?? []
  const current = user?.department
  return (
    <Modal title={user ? 'Edit user' : 'New user'} onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        <Field label="Full name" error={errors.fullName}>{(p) => <Input {...p} required maxLength={120} value={form.fullName} onChange={set('fullName')} />}</Field>
        {!user && <>
          <Field label="Email" error={errors.email}>{(p) => <Input {...p} type="email" required value={form.email} onChange={set('email')} />}</Field>
          <Field label="Initial password" error={errors.password} hint="At least 8 characters with a letter and a digit">{(p) => <Input {...p} type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={form.password} onChange={set('password')} />}</Field>
        </>}
        <Field label="Job title">{(p) => <Input {...p} maxLength={120} value={form.jobTitle} onChange={set('jobTitle')} />}</Field>
        <div className="grid grid-cols-2 gap-4">
          <Field label="Role" hint={self ? 'You cannot change your own role' : undefined}>{(p) => <Select {...p} disabled={self} value={form.role} onChange={set('role')}>{roles.map(([value, text]) => <option key={value} value={value}>{text}</option>)}</Select>}</Field>
          <Field label="Department">
            {(p) => (
              <Select {...p} value={form.departmentId} onChange={set('departmentId')}>
                <option value="">None</option>
                {current && !departments.some((d) => d.id === current.id) && <option value={current.id}>{current.name}</option>}
                {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
              </Select>
            )}
          </Field>
        </div>
        {form.role === 'SUPPORT_ENGINEER' && <Field label="Support team">{(p) => <Select {...p} value={form.supportTeam} onChange={set('supportTeam')}><Options values={TEAMS} /></Select>}</Field>}
        {user && !self && <label className="flex items-center gap-2"><input type="checkbox" className="accent-accent" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />Account is active</label>}
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={save.isPending}>Save</Button></div>
      </form>
    </Modal>
  )
}

export function UsersPage() {
  const [text, setText] = useState('')
  const [role, setRole] = useState('')
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<'new' | User | null>(null)
  const q = useDebounced(text)
  const params = { q: q || undefined, role: role || undefined, page, size: 15 }
  const query = useQuery({ queryKey: ['users', params], queryFn: () => api.get<Page<User>>('/users', params), placeholderData: keepPreviousData })
  return (
    <>
      <PageHeader title="Users"><Button icon={UserPlus} onClick={() => setDialog('new')}>New user</Button></PageHeader>
      <Card flush>
        <div className="flex flex-wrap gap-2 border-b p-3">
          <Input type="search" aria-label="Search users" placeholder="Search by name or email" className="min-w-52 flex-1" value={text} onChange={(e) => { setText(e.target.value); setPage(0) }} />
          <Select aria-label="Role" className="w-auto!" value={role} onChange={(e) => { setRole(e.target.value); setPage(0) }}><option value="">Any role</option>{roles.map(([value, name]) => <option key={value} value={value}>{name}</option>)}</Select>
        </div>
        <QueryView query={query} rows={8}>
          {(data) => (
            <>
              {data.items.length === 0 ? <Empty icon={Users} title="No users found" /> : (
                <Table head={['Name', 'Role', 'Department', 'Team', 'Status', 'Last sign-in', '']}>
                  {data.items.map((u) => (
                    <tr key={u.id}>
                      <td className="w-full"><div className="flex items-center gap-2.5"><Avatar name={u.fullName} /><div><p className="font-medium">{u.fullName}</p><p className="text-xs text-muted">{u.email}</p></div></div></td>
                      <td className="whitespace-nowrap">{roleLabel[u.role]}</td>
                      <td className="whitespace-nowrap text-muted">{u.department?.name ?? '–'}</td>
                      <td className="whitespace-nowrap text-muted">{label(u.supportTeam)}</td>
                      <td>{u.active ? <Badge tone="good">Active</Badge> : <Badge>Inactive</Badge>}</td>
                      <td className="whitespace-nowrap text-muted">{u.lastLoginAt ? timeAgo(u.lastLoginAt) : 'Never'}</td>
                      <td><Button small variant="ghost" icon={Pencil} onClick={() => setDialog(u)}>Edit</Button></td>
                    </tr>
                  ))}
                </Table>
              )}
              <Pagination {...data} onChange={setPage} />
            </>
          )}
        </QueryView>
      </Card>
      {dialog && <UserDialog user={dialog === 'new' ? null : dialog} onClose={() => setDialog(null)} />}
    </>
  )
}
