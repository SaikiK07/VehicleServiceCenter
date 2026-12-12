import type {
  ButtonHTMLAttributes,
  InputHTMLAttributes,
  ReactNode,
  SelectHTMLAttributes,
  TextareaHTMLAttributes,
} from 'react'
import { statusLabel } from '../format'
import { Icon, type IconName } from './Icons'

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger'
type ButtonSize = 'sm' | 'md'

const buttonVariants: Record<ButtonVariant, string> = {
  primary:
    'border border-brand bg-brand text-white hover:bg-brand-dark hover:border-brand-dark active:translate-y-px',
  secondary:
    'border border-line bg-surface text-ink hover:border-ink/45 hover:bg-paper active:translate-y-px',
  ghost: 'border border-transparent text-ink-soft hover:bg-muted hover:text-ink active:translate-y-px',
  danger:
    'border border-danger bg-danger text-white hover:bg-[#87291f] hover:border-[#87291f] active:translate-y-px',
}

const buttonSizes: Record<ButtonSize, string> = {
  sm: 'h-7 px-2.5 text-[11.5px]',
  md: 'h-9 px-3.5 text-[12.5px]',
}

export function Button({
  variant = 'primary',
  size = 'md',
  className = '',
  type = 'button',
  children,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: ButtonVariant
  size?: ButtonSize
}) {
  return (
    <button
      type={type}
      className={`inline-flex shrink-0 items-center justify-center gap-1.5 rounded-[3px] font-medium transition-[background-color,border-color,transform] duration-100 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand/35 focus-visible:ring-offset-2 focus-visible:ring-offset-paper disabled:cursor-not-allowed disabled:opacity-45 ${buttonVariants[variant]} ${buttonSizes[size]} ${className}`}
      {...props}
    >
      {children}
    </button>
  )
}

type Tone = 'brand' | 'amber' | 'slate' | 'danger' | 'neutral'

const badgeTones: Record<Tone, { wrap: string; dot: string }> = {
  brand: { wrap: 'border-brand/30 bg-brand-soft/70 text-brand-dark', dot: 'bg-brand' },
  amber: { wrap: 'border-amber/30 bg-amber-soft/80 text-amber', dot: 'bg-amber' },
  slate: { wrap: 'border-slate/25 bg-slate-soft text-slate', dot: 'bg-slate' },
  danger: { wrap: 'border-danger/30 bg-danger-soft text-danger', dot: 'bg-danger' },
  neutral: { wrap: 'border-line bg-muted/70 text-ink-soft', dot: 'bg-ink-soft/60' },
}

/** A stencilled state tag: hairline box, one square of colour, mono letters. */
export function Badge({
  tone = 'neutral',
  children,
  className = '',
}: {
  tone?: Tone
  children: ReactNode
  className?: string
}) {
  const style = badgeTones[tone]
  return (
    <span
      className={`inline-flex h-[20px] items-center gap-1.5 rounded-[2px] border px-1.5 font-mono text-[10.5px] whitespace-nowrap uppercase tracking-[0.06em] ${style.wrap} ${className}`}
    >
      <span className={`h-[5px] w-[5px] shrink-0 ${style.dot}`} aria-hidden="true" />
      {children}
    </span>
  )
}

const statusTones: Record<string, Tone> = {
  RECEIVED: 'slate',
  IN_PROGRESS: 'amber',
  COMPLETED: 'brand',
  DELIVERED: 'neutral',
  UNPAID: 'amber',
  PARTIALLY_PAID: 'slate',
  PAID: 'brand',
}

export function StatusBadge({ status }: { status: string }) {
  return <Badge tone={statusTones[status] ?? 'neutral'}>{statusLabel(status)}</Badge>
}

export function Card({
  className = '',
  children,
}: {
  className?: string
  children: ReactNode
}) {
  return (
    <section className={`rounded-[3px] border border-line bg-surface ${className}`}>
      {children}
    </section>
  )
}

export function CardHeader({
  title,
  description,
  action,
}: {
  title: ReactNode
  description?: ReactNode
  action?: ReactNode
}) {
  return (
    <div className="flex flex-wrap items-start justify-between gap-3 border-b border-line px-4 py-3">
      <div className="min-w-0">
        <h2 className="text-[13.5px] font-semibold tracking-[-0.015em] text-ink">{title}</h2>
        {description && (
          <p className="mt-0.5 text-[12px] leading-relaxed text-ink-soft">{description}</p>
        )}
      </div>
      {action}
    </div>
  )
}

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string
  title: string
  description?: ReactNode
  actions?: ReactNode
}) {
  return (
    <div className="mb-5 border-b border-line pb-4">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="min-w-0">
          {eyebrow && (
            <p className="mb-1.5 flex items-center gap-2 font-mono text-[10.5px] uppercase tracking-[0.16em] text-ink-soft">
              <span className="h-[2px] w-5 bg-brand" aria-hidden="true" />
              {eyebrow}
            </p>
          )}
          <h1 className="text-[27px] leading-[1.1] font-medium tracking-[-0.03em] text-ink sm:text-[31px]">
            {title}
          </h1>
          {description && (
            <p className="mt-1.5 max-w-2xl text-[13px] leading-relaxed text-ink-soft">
              {description}
            </p>
          )}
        </div>
        {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
      </div>
    </div>
  )
}

/** A ledger figure, made to sit in a divided strip rather than alone. */
export function Stat({
  label,
  value,
  hint,
  icon,
  emphasis = false,
}: {
  label: string
  value: ReactNode
  hint?: ReactNode
  icon?: IconName
  emphasis?: boolean
}) {
  return (
    <div className="px-4 py-3.5">
      <div className="flex items-start justify-between gap-3">
        <p className="text-[11.5px] leading-snug text-ink-soft">{label}</p>
        {icon && <Icon name={icon} className="mt-0.5 h-[14px] w-[14px] text-ink-soft/50" />}
      </div>
      <p
        className={`tnum mt-2 font-mono text-[28px] leading-none tracking-[-0.03em] ${
          emphasis ? 'text-brand' : 'text-ink'
        }`}
      >
        {value}
      </p>
      {hint && <p className="mt-1.5 text-[11px] leading-snug text-ink-soft">{hint}</p>}
    </div>
  )
}

export const inputClass =
  'h-[36px] w-full rounded-[2px] border border-line bg-surface px-2.5 text-[13px] text-ink shadow-[inset_0_1px_0_rgb(0_0_0/0.04)] placeholder:text-ink-soft/55 hover:border-ink-soft/45 focus:border-brand focus:ring-1 focus:ring-brand focus:outline-none disabled:cursor-not-allowed disabled:bg-muted disabled:text-ink-soft aria-invalid:border-danger'

export function Input({ className = '', ...props }: InputHTMLAttributes<HTMLInputElement>) {
  return <input className={`${inputClass} ${className}`} {...props} />
}

export function Select({
  className = '',
  children,
  ...props
}: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <div className="relative">
      <select className={`${inputClass} appearance-none pr-8 ${className}`} {...props}>
        {children}
      </select>
      <Icon
        name="chevronDown"
        className="pointer-events-none absolute top-1/2 right-2.5 h-3.5 w-3.5 -translate-y-1/2 text-ink-soft/60"
      />
    </div>
  )
}

export function Textarea({
  className = '',
  ...props
}: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return (
    <textarea
      className={`min-h-[88px] w-full resize-y rounded-[2px] border border-line bg-surface px-2.5 py-2 text-[13px] leading-relaxed text-ink shadow-[inset_0_1px_0_rgb(0_0_0/0.04)] placeholder:text-ink-soft/55 hover:border-ink-soft/45 focus:border-brand focus:ring-1 focus:ring-brand focus:outline-none aria-invalid:border-danger ${className}`}
      {...props}
    />
  )
}

export function Field({
  label,
  hint,
  error,
  required,
  children,
  className = '',
}: {
  label: string
  hint?: ReactNode
  error?: string | null
  required?: boolean
  children: ReactNode
  className?: string
}) {
  return (
    <label className={`block ${className}`}>
      <span className="mb-1 flex items-center gap-1 text-[11.5px] font-medium text-ink-soft">
        {label}
        {required && <span className="text-danger">*</span>}
      </span>
      {children}
      {error ? (
        <span className="mt-1 block text-[11px] text-danger">{error}</span>
      ) : hint ? (
        <span className="mt-1 block text-[11px] leading-snug text-ink-soft/85">{hint}</span>
      ) : null}
    </label>
  )
}

export function SearchBox({
  value,
  onChange,
  placeholder = 'Search',
  className = '',
}: {
  value: string
  onChange: (value: string) => void
  placeholder?: string
  className?: string
}) {
  return (
    <div className={`relative ${className}`}>
      <Icon
        name="search"
        className="pointer-events-none absolute top-1/2 left-2.5 h-3.5 w-3.5 -translate-y-1/2 text-ink-soft/60"
      />
      <input
        type="search"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
        className={`${inputClass} pl-8`}
      />
    </div>
  )
}

/** Underline tabs: the active one is the only one with a blue rule under it. */
export function Tabs<T extends string>({
  items,
  value,
  onChange,
}: {
  items: { value: T; label: string; count?: number }[]
  value: T
  onChange: (value: T) => void
}) {
  return (
    <div
      className="-mb-px flex flex-wrap items-center gap-0 overflow-x-auto border-b border-line"
      role="tablist"
    >
      {items.map((item) => {
        const active = item.value === value
        return (
          <button
            key={item.value}
            type="button"
            role="tab"
            aria-selected={active}
            onClick={() => onChange(item.value)}
            className={`-mb-px inline-flex h-9 items-center gap-1.5 border-b-2 px-3 text-[12.5px] transition-colors ${
              active
                ? 'border-brand font-semibold text-ink'
                : 'border-transparent text-ink-soft hover:border-line hover:text-ink'
            }`}
          >
            {item.label}
            {item.count !== undefined && (
              <span
                className={`tnum font-mono text-[10.5px] ${
                  active ? 'text-brand' : 'text-ink-soft/65'
                }`}
              >
                {item.count}
              </span>
            )}
          </button>
        )
      })}
    </div>
  )
}

export const thClass =
  'whitespace-nowrap border-b border-line bg-muted/45 px-3.5 py-2 text-left font-mono text-[10px] font-medium uppercase tracking-[0.1em] text-ink-soft'
export const tdClass = 'px-3.5 py-2.5 align-middle text-[12.5px]'
export const rowClass = 'border-b border-line/70 transition-colors last:border-0 hover:bg-muted/40'

export function EmptyState({
  icon = 'info',
  title,
  description,
  action,
}: {
  icon?: IconName
  title: string
  description?: ReactNode
  action?: ReactNode
}) {
  return (
    <div className="flex flex-col items-center justify-center px-6 py-12 text-center">
      <span className="grid h-9 w-9 place-items-center rounded-[2px] border border-line bg-paper text-ink-soft">
        <Icon name={icon} className="h-[16px] w-[16px]" />
      </span>
      <p className="mt-3 text-[13.5px] font-medium text-ink">{title}</p>
      {description && (
        <p className="mt-1 max-w-sm text-[12px] leading-relaxed text-ink-soft">{description}</p>
      )}
      {action && <div className="mt-4">{action}</div>}
    </div>
  )
}

export function Spinner({ className = 'h-4 w-4' }: { className?: string }) {
  return (
    <svg className={`animate-spin ${className}`} viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="9" stroke="currentColor" strokeOpacity="0.2" strokeWidth="3" />
      <path
        d="M21 12a9 9 0 0 0-9-9"
        stroke="currentColor"
        strokeWidth="3"
        strokeLinecap="round"
      />
    </svg>
  )
}

export function LoadingBlock({ label = 'Loading…' }: { label?: string }) {
  return (
    <div className="flex items-center gap-2.5 px-4 py-10 text-[12.5px] text-ink-soft">
      <Spinner />
      {label}
    </div>
  )
}

export function ErrorBlock({
  message,
  onRetry,
}: {
  message: string
  onRetry?: () => void
}) {
  return (
    <div className="m-4 rounded-[2px] border border-danger/25 bg-danger-soft px-3.5 py-3">
      <div className="flex items-start gap-2.5">
        <Icon name="alert" className="mt-0.5 h-4 w-4 shrink-0 text-danger" />
        <div className="min-w-0 flex-1">
          <p className="text-[12.5px] font-semibold text-danger">Could not load this screen</p>
          <p className="mt-0.5 text-[12px] leading-relaxed text-danger/85">{message}</p>
        </div>
        {onRetry && (
          <Button variant="secondary" size="sm" onClick={onRetry}>
            Retry
          </Button>
        )}
      </div>
    </div>
  )
}

export function FormError({ message }: { message: string | null }) {
  if (!message) return null
  return (
    <div
      role="alert"
      className="flex items-start gap-2 rounded-[2px] border border-danger/25 bg-danger-soft px-3 py-2 text-[12px] leading-snug text-danger"
    >
      <Icon name="alert" className="mt-0.5 h-3.5 w-3.5 shrink-0" />
      <span>{message}</span>
    </div>
  )
}

export function Facts({
  items,
}: {
  items: { label: string; value: ReactNode }[]
}) {
  return (
    <dl className="divide-y divide-line/70">
      {items.map((item) => (
        <div key={item.label} className="flex items-start justify-between gap-4 py-2">
          <dt className="text-[11.5px] text-ink-soft">{item.label}</dt>
          <dd className="text-right text-[12px] font-medium text-ink">{item.value}</dd>
        </div>
      ))}
    </dl>
  )
}
