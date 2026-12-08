import { ChevronLeft, ChevronRight, CircleAlert, LoaderCircle, X, type LucideIcon } from 'lucide-react'
import {
  useEffect, useId, useRef,
  type ButtonHTMLAttributes, type ComponentProps, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes,
} from 'react'
import { errorMessage } from '../api/client'
import { initials, label } from '../lib/format'

export const cx = (...parts: (string | false | null | undefined)[]) => parts.filter(Boolean).join(' ')

const buttonStyles = {
  primary: 'bg-accent text-accent-ink hover:brightness-110',
  secondary: 'border bg-surface hover:bg-raised',
  ghost: 'text-muted hover:bg-raised hover:text-ink',
  danger: 'border border-bad/40 bg-surface text-bad hover:bg-bad-soft',
}

export const buttonClass = (variant: keyof typeof buttonStyles = 'primary', small = false) =>
  cx(
    'inline-flex items-center justify-center gap-1.5 rounded-md font-medium whitespace-nowrap transition disabled:cursor-not-allowed disabled:opacity-50',
    small ? 'h-7 px-2.5 text-xs' : 'h-9 px-3.5',
    buttonStyles[variant],
  )

export function Button({ variant = 'primary', small, busy, icon: Icon, children, className, disabled, type = 'button', ...rest }:
  ButtonHTMLAttributes<HTMLButtonElement> & { variant?: keyof typeof buttonStyles; small?: boolean; busy?: boolean; icon?: LucideIcon }) {
  const size = small ? 14 : 16
  return (
    <button type={type} disabled={disabled || busy} className={cx(buttonClass(variant, small), className)} {...rest}>
      {busy ? <LoaderCircle size={size} className="animate-spin" aria-hidden /> : Icon && <Icon size={size} aria-hidden />}
      {children}
    </button>
  )
}

export function IconButton({ icon: Icon, title, ...rest }: ButtonHTMLAttributes<HTMLButtonElement> & { icon: LucideIcon; title: string }) {
  return (
    <button type="button" title={title} aria-label={title} {...rest}
      className={cx('inline-flex size-9 items-center justify-center rounded-md text-muted transition hover:bg-raised hover:text-ink', rest.className)}>
      <Icon size={18} aria-hidden />
    </button>
  )
}

const controlClass =
  'w-full rounded-md border bg-surface px-3 text-ink placeholder:text-muted/70 focus:border-accent focus:outline-none focus:ring-2 focus:ring-accent/25 disabled:opacity-60 aria-invalid:border-bad'

export function Field({ label: text, hint, error, children }: {
  label: string; hint?: string; error?: string; children: (props: { id: string; 'aria-invalid'?: boolean; 'aria-describedby'?: string }) => ReactNode
}) {
  const id = useId()
  const note = error ?? hint
  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="block font-medium">{text}</label>
      {children({ id, 'aria-invalid': error ? true : undefined, 'aria-describedby': note ? `${id}-note` : undefined })}
      {note && <p id={`${id}-note`} className={cx('text-xs', error ? 'text-bad' : 'text-muted')}>{note}</p>}
    </div>
  )
}

export const Input = ({ className, ...rest }: InputHTMLAttributes<HTMLInputElement> & { ref?: ComponentProps<'input'>['ref'] }) => (
  <input className={cx(controlClass, 'h-9', className)} {...rest} />
)
export const Textarea = ({ className, ...rest }: TextareaHTMLAttributes<HTMLTextAreaElement>) => (
  <textarea className={cx(controlClass, 'py-2 leading-relaxed', className)} {...rest} />
)
export const Select = ({ className, ...rest }: SelectHTMLAttributes<HTMLSelectElement>) => (
  <select className={cx(controlClass, 'h-9 pr-8', className)} {...rest} />
)

export const Options = ({ values, all }: { values: readonly string[]; all?: string }) => (
  <>
    {all !== undefined && <option value="">{all}</option>}
    {values.map((v) => <option key={v} value={v}>{label(v)}</option>)}
  </>
)

export function Card({ title, action, children, className, flush }: {
  title?: ReactNode; action?: ReactNode; children: ReactNode; className?: string; flush?: boolean
}) {
  return (
    <section className={cx('min-w-0 rounded-lg border bg-surface', className)}>
      {(title || action) && (
        <header className="flex min-h-12 items-center justify-between gap-3 border-b px-4 py-2">
          <h2 className="font-semibold">{title}</h2>
          {action}
        </header>
      )}
      <div className={flush ? '' : 'p-4'}>{children}</div>
    </section>
  )
}

const tones = {
  neutral: 'bg-raised text-muted',
  accent: 'bg-accent-soft text-accent-text',
  good: 'bg-good-soft text-good',
  warn: 'bg-warn-soft text-warn',
  bad: 'bg-bad-soft text-bad',
  info: 'bg-info-soft text-info',
}
export type Tone = keyof typeof tones

export const Badge = ({ tone = 'neutral', icon: Icon, children }: { tone?: Tone; icon?: LucideIcon; children: ReactNode }) => (
  <span className={cx('inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-xs font-medium whitespace-nowrap', tones[tone])}>
    {Icon && <Icon size={12} aria-hidden />}
    {children}
  </span>
)

export const Avatar = ({ name }: { name: string }) => (
  <span aria-hidden className="inline-flex size-7 shrink-0 items-center justify-center rounded-full bg-accent-soft text-[11px] font-semibold text-accent-text">
    {initials(name)}
  </span>
)

export function PageHeader({ title, description, children }: { title: string; description?: string; children?: ReactNode }) {
  return (
    <div className="mb-6 flex flex-wrap items-end justify-between gap-3">
      <div className="min-w-0">
        <h1 className="text-2xl font-semibold tracking-tight">{title}</h1>
        {description && <p className="mt-1 max-w-2xl text-muted">{description}</p>}
      </div>
      {children && <div className="flex flex-wrap items-center gap-2">{children}</div>}
    </div>
  )
}

export const Loading = ({ rows = 4 }: { rows?: number }) => (
  <div role="status" aria-label="Loading" className="space-y-3 p-4">
    {Array.from({ length: rows }, (_, i) => <div key={i} className="h-5 animate-pulse rounded bg-raised" style={{ width: `${95 - ((i * 17) % 40)}%` }} />)}
  </div>
)

export const Empty = ({ icon: Icon, title, children }: { icon: LucideIcon; title: string; children?: ReactNode }) => (
  <div className="flex flex-col items-center px-6 py-12 text-center">
    <Icon size={28} className="mb-3 text-muted" strokeWidth={1.5} aria-hidden />
    <p className="font-medium">{title}</p>
    {children && <div className="mt-1 max-w-sm text-muted">{children}</div>}
  </div>
)

export const ErrorState = ({ error, retry }: { error: unknown; retry?: () => void }) => (
  <div role="alert" className="flex flex-col items-center px-6 py-12 text-center">
    <CircleAlert size={28} className="mb-3 text-bad" strokeWidth={1.5} aria-hidden />
    <p className="font-medium">This could not be loaded</p>
    <p className="mt-1 mb-4 max-w-md text-muted">{errorMessage(error)}</p>
    {retry && <Button variant="secondary" onClick={retry}>Try again</Button>}
  </div>
)

/** Renders the loading, error and success state of a query. Old data stays visible while refreshing. */
export function QueryView<T>({ query, children, rows }: {
  query: { data: T | undefined; error: unknown; refetch: () => unknown }; children: (data: T) => ReactNode; rows?: number
}) {
  if (query.data !== undefined) return <>{children(query.data)}</>
  if (query.error) return <ErrorState error={query.error} retry={() => void query.refetch()} />
  return <Loading rows={rows} />
}

export function Pagination({ page, totalPages, totalItems, onChange }: { page: number; totalPages: number; totalItems: number; onChange: (page: number) => void }) {
  return (
    <nav aria-label="Pagination" className="flex items-center justify-between border-t px-4 py-2 text-muted">
      <span>{totalItems} {totalItems === 1 ? 'result' : 'results'}</span>
      {totalPages > 1 && (
        <span className="flex items-center gap-1">
          <IconButton icon={ChevronLeft} title="Previous page" disabled={page === 0} className="disabled:opacity-40" onClick={() => onChange(page - 1)} />
          <span className="tabular-nums">{page + 1} / {totalPages}</span>
          <IconButton icon={ChevronRight} title="Next page" disabled={page >= totalPages - 1} className="disabled:opacity-40" onClick={() => onChange(page + 1)} />
        </span>
      )}
    </nav>
  )
}

/** Native dialog: focus trapping, Escape and the inert background come from the browser. */
export function Modal({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current
    dialog?.showModal()
    return () => dialog?.close()
  }, [])
  return (
    <dialog ref={ref} aria-label={title} onCancel={(e) => { e.preventDefault(); onClose() }}
      className="m-auto w-[min(34rem,calc(100vw-2rem))] rounded-lg border bg-surface text-ink shadow-2xl">
      <header className="flex items-center justify-between border-b py-2 pr-2 pl-5">
        <h2 className="text-base font-semibold">{title}</h2>
        <IconButton icon={X} title="Close" onClick={onClose} />
      </header>
      <div className="p-5">{children}</div>
    </dialog>
  )
}

export function Confirm({ title, children, action, busy, onConfirm, onClose }: {
  title: string; children: ReactNode; action: string; busy?: boolean; onConfirm: () => void; onClose: () => void
}) {
  return (
    <Modal title={title} onClose={onClose}>
      <div className="text-muted">{children}</div>
      <div className="mt-6 flex justify-end gap-2">
        <Button variant="secondary" onClick={onClose}>Cancel</Button>
        <Button variant="danger" busy={busy} onClick={onConfirm}>{action}</Button>
      </div>
    </Modal>
  )
}

export function Tabs<T extends string>({ value, onChange, tabs }: { value: T; onChange: (value: T) => void; tabs: { value: T; label: ReactNode }[] }) {
  return (
    <div className="flex gap-1 overflow-x-auto border-b px-2">
      {tabs.map((tab) => (
        <button key={tab.value} type="button" aria-pressed={tab.value === value} onClick={() => onChange(tab.value)}
          className={cx('-mb-px border-b-2 px-3 py-2.5 font-medium whitespace-nowrap transition',
            tab.value === value ? 'border-accent text-ink' : 'border-transparent text-muted hover:text-ink')}>
          {tab.label}
        </button>
      ))}
    </div>
  )
}

export const Table = ({ head, children }: { head: ReactNode[]; children: ReactNode }) => (
  <div className="overflow-x-auto">
    <table className="w-full text-left [&_td]:px-4 [&_td]:py-2.5 [&_th]:px-4 [&_th]:py-2">
      <thead>
        <tr className="border-b text-xs text-muted">
          {head.map((cell, i) => <th key={i} scope="col" className="font-medium whitespace-nowrap">{cell}</th>)}
        </tr>
      </thead>
      <tbody className="divide-y">{children}</tbody>
    </table>
  </div>
)

export function Stat({ label: text, value, tone, hint }: { label: string; value: ReactNode; tone?: 'bad' | 'warn'; hint?: string }) {
  return (
    <div className="rounded-lg border bg-surface px-4 py-3">
      <p className="text-muted">{text}</p>
      <p className={cx('mt-1 text-2xl font-semibold tracking-tight', tone === 'bad' && 'text-bad', tone === 'warn' && 'text-warn')}>{value}</p>
      {hint && <p className="mt-0.5 text-xs text-muted">{hint}</p>}
    </div>
  )
}
