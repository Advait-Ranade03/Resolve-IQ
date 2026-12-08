import { useQuery } from '@tanstack/react-query'
import { useState, type ReactNode } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { api, errorMessage, fieldErrors } from '../api/client'
import type { AuthResponse, Ref } from '../api/types'
import { Logo } from '../components/Layout'
import { Button, Field, Input, Select } from '../components/ui'
import { useAuth } from '../lib/auth'
import { useAction } from '../lib/hooks'

function AuthLayout({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  const { user } = useAuth()
  const from = (useLocation().state as { from?: string } | null)?.from ?? '/'
  if (user) return <Navigate to={from} replace />
  return (
    <main className="flex min-h-screen items-center justify-center p-4">
      <div className="w-full max-w-sm">
        <Logo />
        <h1 className="mt-8 text-2xl font-semibold tracking-tight">{title}</h1>
        <p className="mt-1 mb-6 text-muted">{subtitle}</p>
        {children}
      </div>
    </main>
  )
}

const FormError = ({ error }: { error: unknown }) =>
  error ? <p role="alert" className="rounded-md bg-bad-soft px-3 py-2 text-bad">{errorMessage(error)}</p> : null

export function LoginPage() {
  const { signIn } = useAuth()
  const [form, setForm] = useState({ email: '', password: '' })
  const login = useAction(() => api.post<AuthResponse>('/auth/login', form), { onSuccess: signIn, quiet: true })
  return (
    <AuthLayout title="Sign in" subtitle="Report problems, follow your tickets and find answers.">
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); login.mutate() }}>
        <FormError error={login.error} />
        <Field label="Email">
          {(p) => <Input {...p} type="email" required autoFocus autoComplete="username" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />}
        </Field>
        <Field label="Password">
          {(p) => <Input {...p} type="password" required autoComplete="current-password" value={form.password} onChange={(e) => setForm({ ...form, password: e.target.value })} />}
        </Field>
        <Button type="submit" busy={login.isPending} className="w-full">Sign in</Button>
      </form>
      <p className="mt-6 text-muted">New here? <Link to="/register" className="font-medium text-accent-text hover:underline">Create an account</Link></p>
    </AuthLayout>
  )
}

export function RegisterPage() {
  const { signIn } = useAuth()
  const [form, setForm] = useState({ fullName: '', email: '', password: '', jobTitle: '', departmentId: '' })
  const info = useQuery({ queryKey: ['registration-info'], queryFn: () => api.get<{ organizationName: string; departments: Ref[] }>('/public/registration-info') })
  const register = useAction(() => api.post<AuthResponse>('/auth/register', form), { onSuccess: signIn, quiet: true })
  const errors = fieldErrors(register.error)
  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })
  return (
    <AuthLayout title="Create an account" subtitle={info.data ? `Employee access for ${info.data.organizationName}.` : 'Employee access.'}>
      <form className="space-y-4" onSubmit={(e) => { e.preventDefault(); register.mutate() }}>
        <FormError error={register.error ?? info.error} />
        <Field label="Full name" error={errors.fullName}>{(p) => <Input {...p} required maxLength={120} autoComplete="name" value={form.fullName} onChange={set('fullName')} />}</Field>
        <Field label="Work email" error={errors.email}>{(p) => <Input {...p} type="email" required autoComplete="username" value={form.email} onChange={set('email')} />}</Field>
        <Field label="Password" error={errors.password} hint="At least 8 characters with a letter and a digit">
          {(p) => <Input {...p} type="password" required minLength={8} maxLength={72} autoComplete="new-password" value={form.password} onChange={set('password')} />}
        </Field>
        <Field label="Job title (optional)" error={errors.jobTitle}>{(p) => <Input {...p} maxLength={120} value={form.jobTitle} onChange={set('jobTitle')} />}</Field>
        <Field label="Department" error={errors.departmentId}>
          {(p) => (
            <Select {...p} required value={form.departmentId} onChange={set('departmentId')}>
              <option value="" disabled>Choose your department</option>
              {info.data?.departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
            </Select>
          )}
        </Field>
        <Button type="submit" busy={register.isPending} className="w-full">Create account</Button>
      </form>
      <p className="mt-6 text-muted">Already registered? <Link to="/login" className="font-medium text-accent-text hover:underline">Sign in</Link></p>
    </AuthLayout>
  )
}
