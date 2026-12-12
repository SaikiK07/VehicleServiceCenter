import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { api } from '../api'
import { formatToday } from '../format'
import { useApi } from '../hooks'
import type { Health } from '../types'
import { Icon, type IconName } from './Icons'

interface NavItem {
  to: string
  label: string
  icon: IconName
  end?: boolean
}

const navItems: NavItem[] = [
  { to: '/', label: 'Overview', icon: 'dashboard', end: true },
  { to: '/customers', label: 'Customers', icon: 'users' },
  { to: '/vehicles', label: 'Vehicles', icon: 'car' },
  { to: '/jobs', label: 'Job cards', icon: 'clipboard' },
  { to: '/invoices', label: 'Invoices', icon: 'receipt' },
  { to: '/inventory', label: 'Inventory', icon: 'box' },
  { to: '/mechanics', label: 'Mechanics', icon: 'wrench' },
]

const sectionNames: [string, string][] = [
  ['/customers', 'Customers'],
  ['/vehicles', 'Vehicles'],
  ['/jobs', 'Job cards'],
  ['/invoices', 'Invoices'],
  ['/inventory', 'Inventory'],
  ['/mechanics', 'Mechanics'],
]

function sectionFor(pathname: string): string {
  const match = sectionNames.find(([prefix]) => pathname.startsWith(prefix))
  return match ? match[1] : 'Overview'
}

function Brand({ onClick }: { onClick?: () => void }) {
  return (
    <Link to="/" onClick={onClick} className="flex items-center gap-2.5 px-4 py-5">
      <span
        className="grid h-9 w-9 shrink-0 place-items-center border border-rail-soft/45 font-mono text-[12px] leading-none font-medium tracking-[0.02em] text-rail-ink"
        aria-hidden="true"
      >
        VSC
      </span>
      <span className="min-w-0">
        <span className="block truncate text-[13px] leading-tight font-medium text-rail-ink">
          Vehicle Service Center
        </span>
        <span className="mt-0.5 block font-mono text-[9.5px] tracking-[0.18em] text-rail-soft/80 uppercase">
          Workshop ledger
        </span>
      </span>
    </Link>
  )
}

function Sidebar({
  health,
  onNavigate,
}: {
  health: { data: Health | null; error: string | null }
  onNavigate?: () => void
}) {
  const online = Boolean(health.data)
  const offline = Boolean(health.error) && !health.data

  return (
    <>
      <div className="border-b border-rail-line">
        <Brand onClick={onNavigate} />
      </div>
      <nav className="flex-1 overflow-y-auto py-3">
        <p className="px-4 pb-2 font-mono text-[9.5px] tracking-[0.2em] text-rail-soft/60 uppercase">
          Workshop
        </p>
        <div>
          {navItems.map((item, index) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.end}
              onClick={onNavigate}
              className={({ isActive }) =>
                `group relative flex items-center gap-2.5 border-l-2 py-2 pr-3 pl-3.5 text-[12.5px] transition-colors ${
                  isActive
                    ? 'border-brand bg-white/[0.06] font-medium text-rail-ink'
                    : 'border-transparent text-rail-soft hover:bg-white/[0.035] hover:text-rail-ink'
                }`
              }
            >
              {({ isActive }) => (
                <>
                  <span
                    className={`w-4 shrink-0 font-mono text-[10px] tabular-nums ${
                      isActive ? 'text-brand-soft' : 'text-rail-soft/45'
                    }`}
                    aria-hidden="true"
                  >
                    {String(index + 1).padStart(2, '0')}
                  </span>
                  <Icon
                    name={item.icon}
                    className={`h-[15px] w-[15px] shrink-0 ${
                      isActive ? 'text-brand-soft' : 'text-rail-soft/70 group-hover:text-rail-ink'
                    }`}
                  />
                  <span className="truncate">{item.label}</span>
                </>
              )}
            </NavLink>
          ))}
        </div>
      </nav>
      <div className="border-t border-rail-line px-4 py-3.5">
        <div className="flex items-center gap-2">
          <span
            className={`h-[6px] w-[6px] ${
              online ? 'bg-brand-soft' : offline ? 'bg-danger' : 'bg-rail-soft/40'
            }`}
            aria-hidden="true"
          />
          <span className="font-mono text-[9.5px] tracking-[0.14em] text-rail-soft uppercase">
            {online ? 'API online' : offline ? 'API offline' : 'Checking'}
          </span>
        </div>
        <p
          className="mt-1.5 truncate font-mono text-[10px] text-rail-soft/70"
          title={health.data ? `${health.data.app} — ${health.data.stage}` : undefined}
        >
          {health.data ? `v${health.data.version} · ${health.data.database}` : 'no server'}
        </p>
      </div>
    </>
  )
}

export default function Layout() {
  const [navOpen, setNavOpen] = useState(false)
  const { pathname } = useLocation()
  const health = useApi('health', api.health)

  // The status dot should notice a server that starts or stops after page load.
  useEffect(() => {
    const timer = window.setInterval(health.reload, 30_000)
    return () => window.clearInterval(timer)
  }, [health.reload])

  useEffect(() => {
    setNavOpen(false)
  }, [pathname])

  const section = sectionFor(pathname)

  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[224px_1fr]">
      <aside className="bp-grid sticky top-0 hidden h-screen flex-col bg-rail lg:flex">
        <Sidebar health={health} />
      </aside>

      {navOpen && (
        <div className="fixed inset-0 z-50 lg:hidden">
          <div
            className="animate-fade absolute inset-0 bg-ink/45"
            onClick={() => setNavOpen(false)}
            aria-hidden="true"
          />
          <aside className="bp-grid animate-fade absolute inset-y-0 left-0 flex w-[252px] flex-col bg-rail">
            <Sidebar health={health} onNavigate={() => setNavOpen(false)} />
          </aside>
        </div>
      )}

      <div className="flex min-w-0 flex-col">
        <header className="sticky top-0 z-30 flex h-[52px] items-center justify-between gap-3 border-b border-line bg-paper/90 px-4 backdrop-blur-sm lg:px-8">
          <div className="flex min-w-0 items-center gap-2.5">
            <button
              type="button"
              onClick={() => setNavOpen(true)}
              aria-label="Open navigation"
              className="grid h-8 w-8 place-items-center rounded-[2px] border border-line bg-surface text-ink-soft transition-colors hover:text-ink lg:hidden"
            >
              <Icon name="menu" className="h-4 w-4" />
            </button>
            <p className="flex items-center gap-2 truncate font-mono text-[10.5px] tracking-[0.14em] text-ink-soft uppercase">
              <span className="hidden text-ink-soft/50 sm:inline">Workshop</span>
              <span className="hidden text-ink-soft/40 sm:inline">/</span>
              <span
                className={
                  pathname === '/' ? 'text-ink' : 'text-ink-soft'
                }
              >
                {section}
              </span>
            </p>
          </div>
          <div className="flex items-center gap-3">
            <span className="hidden font-mono text-[11px] text-ink-soft sm:block">
              {formatToday()}
            </span>
            <Link
              to="/jobs?new=1"
              className="inline-flex h-[30px] items-center gap-1.5 rounded-[3px] border border-brand bg-brand px-2.5 text-[12px] font-medium text-white transition-colors hover:border-brand-dark hover:bg-brand-dark"
            >
              <Icon name="plus" className="h-3.5 w-3.5" />
              New job
            </Link>
          </div>
        </header>

        <main className="flex-1 px-4 pt-6 pb-16 lg:px-8 lg:pt-7">
          <div className="mx-auto w-full max-w-[1360px]">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  )
}
