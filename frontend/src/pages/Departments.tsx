import { useQuery } from '@tanstack/react-query'
import { Building2, Pencil, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { api, fieldErrors } from '../api/client'
import type { Department } from '../api/types'
import { Badge, Button, Card, Confirm, Empty, Field, Input, Modal, PageHeader, QueryView, Table, Textarea } from '../components/ui'
import { useAction } from '../lib/hooks'

const REFRESH = ['departments', 'registration-info']

function DepartmentDialog({ department, onClose }: { department: Department | null; onClose: () => void }) {
  const [form, setForm] = useState({ name: department?.name ?? '', description: department?.description ?? '', active: department?.active ?? true })
  const save = useAction(() => (department ? api.put(`/departments/${department.id}`, form) : api.post('/departments', form)), { refresh: REFRESH, onSuccess: onClose, success: 'Department saved' })
  return (
    <Modal title={department ? 'Edit department' : 'New department'} onClose={onClose}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); save.mutate() }}>
        <Field label="Name" error={fieldErrors(save.error).name}>{(p) => <Input {...p} required maxLength={120} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />}</Field>
        <Field label="Description">{(p) => <Textarea {...p} rows={3} maxLength={500} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} />}</Field>
        <label className="flex items-center gap-2"><input type="checkbox" className="accent-accent" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />New employees can choose this department</label>
        <div className="flex justify-end gap-2"><Button variant="secondary" onClick={onClose}>Cancel</Button><Button type="submit" busy={save.isPending}>Save</Button></div>
      </form>
    </Modal>
  )
}

export function DepartmentsPage() {
  const [editing, setEditing] = useState<'new' | Department | null>(null)
  const [deleting, setDeleting] = useState<Department | null>(null)
  const query = useQuery({ queryKey: ['departments'], queryFn: () => api.get<Department[]>('/departments') })
  const remove = useAction((id: string) => api.delete(`/departments/${id}`), { refresh: REFRESH, onSuccess: () => setDeleting(null), success: 'Department deleted' })
  return (
    <>
      <PageHeader title="Departments"><Button icon={Plus} onClick={() => setEditing('new')}>New department</Button></PageHeader>
      <Card flush>
        <QueryView query={query}>
          {(list) => list.length === 0 ? <Empty icon={Building2} title="No departments yet">Employees need one to register.</Empty> : (
            <Table head={['Department', 'Users', 'Open tickets', 'Status', '']}>
              {list.map((d) => (
                <tr key={d.id}>
                  <td className="w-full"><p className="font-medium">{d.name}</p><p className="text-xs text-muted">{d.description}</p></td>
                  <td className="tabular-nums">{d.userCount}</td><td className="tabular-nums">{d.openTicketCount}</td>
                  <td>{d.active ? <Badge tone="good">Active</Badge> : <Badge>Inactive</Badge>}</td>
                  <td className="whitespace-nowrap"><Button small variant="ghost" icon={Pencil} onClick={() => setEditing(d)}>Edit</Button><Button small variant="ghost" icon={Trash2} onClick={() => setDeleting(d)}>Delete</Button></td>
                </tr>
              ))}
            </Table>
          )}
        </QueryView>
      </Card>
      {editing && <DepartmentDialog department={editing === 'new' ? null : editing} onClose={() => setEditing(null)} />}
      {deleting && <Confirm title="Delete department" action="Delete" busy={remove.isPending} onClose={() => setDeleting(null)} onConfirm={() => remove.mutate(deleting.id)}>“{deleting.name}” can only be deleted while it has no users or tickets. Otherwise deactivate it.</Confirm>}
    </>
  )
}
