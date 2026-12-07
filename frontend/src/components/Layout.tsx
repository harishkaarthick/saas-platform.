import { AnimatePresence, motion } from 'framer-motion'
import {
  Activity,
  BarChart3,
  Bell,
  BookOpen,
  Building2,
  ChevronLeft,
  CreditCard,
  FileClock,
  Gauge,
  Key,
  LifeBuoy,
  LogOut,
  Menu,
  Moon,
  Plug,
  Search,
  Settings,
  Shield,
  Sun,
  Users,
  X
} from 'lucide-react'
import { ReactNode, useMemo, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router-dom'
import { useTheme } from '@/contexts/ThemeContext'
import { useAuthStore } from '@/store/auth'
import { organizationApi } from '@/lib/api'

const navGroups = [
  {
    label: 'Operate',
    items: [
      { path: '/dashboard', label: 'Overview', icon: Gauge },
      { path: '/analytics', label: 'Analytics', icon: BarChart3 },
      { path: '/tickets', label: 'Tickets', icon: LifeBuoy },
      { path: '/users', label: 'Users', icon: Users }
    ]
  },
  {
    label: 'Platform',
    items: [
      { path: '/api-keys', label: 'API Keys', icon: Key },
      { path: '/integrations', label: 'Integrations', icon: Plug },
      { path: '/billing', label: 'Billing', icon: CreditCard },
      { path: '/audit-logs', label: 'Audit Logs', icon: FileClock }
    ]
  },
  {
    label: 'Workspace',
    items: [
      { path: '/workspace', label: 'Workspace', icon: Building2 },
      { path: '/settings', label: 'Settings', icon: Settings },
      { path: '/organization', label: 'Organization', icon: Users },
      { path: '/api-docs', label: 'API Docs', icon: BookOpen },
      { path: '/profile', label: 'Profile', icon: Shield }
    ]
  }
]

function Sidebar({ collapsed, onClose }: { collapsed: boolean; onClose?: () => void }) {
  const location = useLocation()
  const selectedWorkspace = useAuthStore((state) => state.selectedWorkspace)
  const organization = useQuery({ queryKey: ['organization'], queryFn: organizationApi.get })
  const workspaceName = organization.data?.name ?? selectedWorkspace?.workspaceName ?? 'Workspace'
  const plan = organization.data?.plan || 'FREE'
  const logout = useAuthStore((state) => state.logout)

  return (
    <aside
      className={`flex h-full flex-col border-r border-slate-200/80 bg-white/85 backdrop-blur-xl transition-all duration-300 dark:border-white/10 dark:bg-zinc-950/85 ${
        collapsed ? 'w-20' : 'w-72'
      }`}
    >
      <div className="flex h-16 items-center gap-3 px-4">
        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-indigo-500 text-white shadow-lg shadow-indigo-500/25">
          <Activity size={21} />
        </div>
        {!collapsed && (
          <div className="min-w-0">
            <p className="truncate text-sm font-semibold text-slate-950 dark:text-white">Apex SaaS</p>
            <p className="truncate text-xs text-slate-500 dark:text-slate-400">{workspaceName}</p>
          </div>
        )}
        {onClose && (
          <button aria-label="Close menu" onClick={onClose} className="ml-auto rounded-xl p-2 text-slate-500 hover:bg-slate-100 dark:hover:bg-white/10">
            <X size={18} />
          </button>
        )}
      </div>

      <div className="mx-4 rounded-2xl border border-slate-200 bg-slate-50 p-3 dark:border-white/10 dark:bg-white/[0.04]">
        <div className="flex items-center gap-3">
          <div className="h-8 w-8 rounded-xl bg-gradient-to-br from-indigo-500 to-emerald-400" />
          {!collapsed && (
            <div className="min-w-0">
              <p className="truncate text-xs font-semibold text-slate-900 dark:text-white">{workspaceName}</p>
              <p className="truncate text-xs text-slate-500">{plan} plan</p>
            </div>
          )}
        </div>
      </div>

      <nav className="flex-1 overflow-y-auto px-3 py-5">
        {navGroups.map((group) => (
          <div key={group.label} className="mb-5">
            {!collapsed && <p className="mb-2 px-3 text-[11px] font-semibold uppercase tracking-[0.18em] text-slate-400">{group.label}</p>}
            <div className="space-y-1">
              {group.items.map((item) => {
                const Icon = item.icon
                const active = location.pathname === item.path || location.pathname.startsWith(`${item.path}/`) || (item.path === '/dashboard' && location.pathname === '/')
                return (
                  <Link
                    key={item.path}
                    to={item.path}
                    className={`group relative flex items-center gap-3 rounded-2xl px-3 py-2.5 text-sm font-medium transition ${
                      active
                        ? 'bg-indigo-500 text-white shadow-lg shadow-indigo-500/20'
                        : 'text-slate-600 hover:bg-slate-100 hover:text-slate-950 dark:text-slate-400 dark:hover:bg-white/10 dark:hover:text-white'
                    }`}
                    title={collapsed ? item.label : undefined}
                  >
                    <Icon size={18} className="shrink-0" />
                    {!collapsed && <span>{item.label}</span>}
                  </Link>
                )
              })}
            </div>
          </div>
        ))}
      </nav>

      <div className="border-t border-slate-200 p-3 dark:border-white/10">
        <button
          onClick={logout}
          className="flex w-full items-center gap-3 rounded-2xl px-3 py-2.5 text-sm font-medium text-slate-500 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-500/10"
        >
          <LogOut size={18} />
          {!collapsed && <span>Log out</span>}
        </button>
      </div>
    </aside>
  )
}

export default function Layout({ children }: { children: ReactNode }) {
  const [collapsed, setCollapsed] = useState(false)
  const [mobileOpen, setMobileOpen] = useState(false)
  const { resolvedTheme, toggleTheme } = useTheme()
  const userEmail = useAuthStore((state) => state.userEmail)
  const location = useLocation()

  const breadcrumb = useMemo(() => {
    const clean = location.pathname === '/' ? 'Dashboard' : location.pathname.split('/').filter(Boolean).join(' / ')
    return clean.replace(/-/g, ' ')
  }, [location.pathname])

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-slate-950 transition-colors duration-300 dark:bg-[#09090B] dark:text-white">
      <div className="fixed inset-y-0 left-0 z-30 hidden lg:block">
        <Sidebar collapsed={collapsed} />
      </div>

      <AnimatePresence>
        {mobileOpen && (
          <motion.div className="fixed inset-0 z-50 lg:hidden" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
            <button aria-label="Close navigation" className="absolute inset-0 bg-slate-950/50" onClick={() => setMobileOpen(false)} />
            <motion.div initial={{ x: -320 }} animate={{ x: 0 }} exit={{ x: -320 }} transition={{ type: 'spring', damping: 28, stiffness: 260 }} className="relative h-full w-72">
              <Sidebar collapsed={false} onClose={() => setMobileOpen(false)} />
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      <div className={`transition-all duration-300 ${collapsed ? 'lg:pl-20' : 'lg:pl-72'}`}>
        <header className="sticky top-0 z-20 border-b border-slate-200/80 bg-[#F8FAFC]/80 backdrop-blur-xl dark:border-white/10 dark:bg-[#09090B]/80">
          <div className="flex h-16 items-center gap-3 px-4 sm:px-6 lg:px-8">
            <button aria-label="Open menu" onClick={() => setMobileOpen(true)} className="rounded-xl p-2 text-slate-500 hover:bg-slate-100 lg:hidden dark:hover:bg-white/10">
              <Menu size={20} />
            </button>
            <button aria-label="Collapse sidebar" onClick={() => setCollapsed((value) => !value)} className="hidden rounded-xl p-2 text-slate-500 hover:bg-slate-100 lg:inline-flex dark:hover:bg-white/10">
              <ChevronLeft size={18} className={`transition ${collapsed ? 'rotate-180' : ''}`} />
            </button>
            <div className="hidden min-w-0 sm:block">
              <p className="text-xs capitalize text-slate-500 dark:text-slate-400">Workspace / {breadcrumb}</p>
              <p className="truncate text-sm font-medium text-slate-900 dark:text-white">Production control plane</p>
            </div>
            <div className="ml-auto flex items-center gap-2">
              <div className="hidden w-72 items-center gap-2 rounded-2xl border border-slate-200 bg-white px-3 py-2 text-sm text-slate-400 shadow-sm md:flex dark:border-white/10 dark:bg-white/5">
                <Search size={16} />
                <span>Search tickets, users, API keys...</span>
              </div>
              <button aria-label="Notifications" className="relative rounded-2xl border border-slate-200 bg-white p-2.5 text-slate-500 shadow-sm hover:text-slate-900 dark:border-white/10 dark:bg-white/5 dark:hover:text-white">
                <Bell size={18} />
                <span className="absolute right-2 top-2 h-2 w-2 rounded-full bg-emerald-500" />
              </button>
              <button aria-label="Toggle theme" onClick={toggleTheme} className="rounded-2xl border border-slate-200 bg-white p-2.5 text-slate-500 shadow-sm hover:text-slate-900 dark:border-white/10 dark:bg-white/5 dark:hover:text-white">
                {resolvedTheme === 'dark' ? <Sun size={18} /> : <Moon size={18} />}
              </button>
              <Link to="/profile" className="flex items-center gap-2 rounded-2xl border border-slate-200 bg-white px-2 py-1.5 shadow-sm dark:border-white/10 dark:bg-white/5">
                <div className="flex h-8 w-8 items-center justify-center rounded-xl bg-slate-900 text-xs font-semibold text-white dark:bg-white dark:text-slate-950">
                  {(userEmail || 'SA').slice(0, 2).toUpperCase()}
                </div>
                <span className="hidden max-w-32 truncate text-sm text-slate-600 dark:text-slate-300 md:block">{userEmail || 'Admin'}</span>
              </Link>
            </div>
          </div>
        </header>

        <main className="px-4 py-6 sm:px-6 lg:px-8">
          <motion.div initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.25 }}>
            {children}
          </motion.div>
        </main>
      </div>
    </div>
  )
}
