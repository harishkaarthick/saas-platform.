import { motion } from 'framer-motion'
import { ArrowRight, Bot, Check, ChevronDown, Globe2, Lock, Mail, Rocket, Shield, Sparkles, Star, Zap } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useTheme } from '@/contexts/ThemeContext'

const logos = ['Northstar', 'Helio', 'Capsule', 'Orbit', 'Mercury']

function MarketingNav() {
  const { resolvedTheme, toggleTheme } = useTheme()
  return (
    <header className="fixed inset-x-0 top-0 z-30 border-b border-white/40 bg-white/80 backdrop-blur-xl dark:border-white/10 dark:bg-zinc-950/75">
      <div className="mx-auto flex h-16 max-w-7xl items-center justify-between px-4 sm:px-6 lg:px-8">
        <Link to="/" className="flex items-center gap-3">
          <div className="flex h-9 w-9 items-center justify-center rounded-2xl bg-indigo-500 text-white shadow-lg shadow-indigo-500/25">
            <Sparkles size={18} />
          </div>
          <span className="text-sm font-semibold text-slate-950 dark:text-white">Apex SaaS</span>
        </Link>
        <nav className="hidden items-center gap-6 text-sm text-slate-600 md:flex dark:text-slate-300">
          <Link to="/features">Features</Link>
          <Link to="/pricing">Pricing</Link>
          <Link to="/docs">Docs</Link>
          <Link to="/blog">Blog</Link>
          <Link to="/contact">Contact</Link>
        </nav>
        <div className="flex items-center gap-2">
          <button aria-label="Toggle theme" onClick={toggleTheme} className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm text-slate-600 dark:border-white/10 dark:bg-white/5 dark:text-slate-200">
            {resolvedTheme === 'dark' ? 'Light' : 'Dark'}
          </button>
          <Link to="/login" className="rounded-xl px-3 py-2 text-sm font-medium text-slate-600 hover:text-slate-950 dark:text-slate-300 dark:hover:text-white">
            Login
          </Link>
          <Link to="/signup" className="rounded-xl bg-slate-950 px-4 py-2 text-sm font-semibold text-white shadow-lg shadow-slate-950/10 dark:bg-white dark:text-slate-950">
            Start
          </Link>
        </div>
      </div>
    </header>
  )
}

function MarketingFooter() {
  return (
    <footer className="border-t border-slate-200 bg-white py-10 dark:border-white/10 dark:bg-zinc-950">
      <div className="mx-auto flex max-w-7xl flex-col gap-6 px-4 text-sm text-slate-500 sm:px-6 lg:flex-row lg:items-center lg:justify-between lg:px-8">
        <div>
          <p className="font-semibold text-slate-950 dark:text-white">Apex SaaS</p>
          <p>Support operations, API control, billing, and analytics in one workspace.</p>
        </div>
        <div className="flex flex-wrap gap-4">
          <Link to="/privacy">Privacy</Link>
          <Link to="/terms">Terms</Link>
          <Link to="/help">Help Center</Link>
          <Link to="/careers">Careers</Link>
        </div>
      </div>
    </footer>
  )
}

export function HomePage() {
  return (
    <div className="min-h-screen bg-[#F8FAFC] text-slate-950 dark:bg-[#09090B] dark:text-white">
      <MarketingNav />
      <section className="relative overflow-hidden pt-28">
        <div className="absolute inset-0 bg-[radial-gradient(circle_at_30%_10%,rgba(99,102,241,0.24),transparent_32%),radial-gradient(circle_at_80%_18%,rgba(16,185,129,0.18),transparent_30%)]" />
        <div className="relative mx-auto max-w-7xl px-4 pb-16 sm:px-6 lg:px-8">
          <div className="grid items-center gap-12 lg:grid-cols-[0.95fr_1.05fr]">
            <motion.div initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }} className="pt-10">
              <div className="mb-5 inline-flex items-center gap-2 rounded-full border border-indigo-200 bg-white/70 px-3 py-1.5 text-sm text-indigo-600 shadow-sm backdrop-blur dark:border-indigo-400/20 dark:bg-white/5 dark:text-indigo-300">
                <Rocket size={15} />
                Series A-ready customer operations
              </div>
              <h1 className="max-w-4xl text-5xl font-semibold tracking-tight sm:text-6xl lg:text-7xl">
                Apex SaaS
              </h1>
              <p className="mt-6 max-w-xl text-lg leading-8 text-slate-600 dark:text-slate-300">
                A polished control plane for support, billing, API access, AI automation, and workspace intelligence.
              </p>
              <div className="mt-8 flex flex-wrap items-center gap-3">
                <Link to="/signup" className="inline-flex items-center gap-2 rounded-2xl bg-indigo-500 px-5 py-3 text-sm font-semibold text-white shadow-xl shadow-indigo-500/25">
                  Create workspace <ArrowRight size={16} />
                </Link>
                <Link to="/features" className="rounded-2xl border border-slate-200 bg-white px-5 py-3 text-sm font-semibold text-slate-700 shadow-sm dark:border-white/10 dark:bg-white/5 dark:text-slate-200">
                  Explore platform
                </Link>
              </div>
              <div className="mt-10 flex flex-wrap items-center gap-6 text-sm text-slate-500 dark:text-slate-400">
                <span className="text-2xl font-semibold text-slate-950 dark:text-white">12,480+</span> active customers
                <span className="text-2xl font-semibold text-slate-950 dark:text-white">99.99%</span> API uptime
              </div>
            </motion.div>
            <motion.div initial={{ opacity: 0, y: 22 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: 0.1 }} className="relative">
              <div className="rounded-2xl border border-white/70 bg-white/90 p-4 shadow-2xl shadow-slate-300/40 backdrop-blur dark:border-white/10 dark:bg-zinc-900/80 dark:shadow-black/40">
                <div className="mb-4 flex items-center justify-between">
                  <div>
                    <p className="text-sm font-semibold">Revenue intelligence</p>
                    <p className="text-xs text-slate-500">Live production dashboard</p>
                  </div>
                  <div className="rounded-full bg-emerald-500/10 px-3 py-1 text-xs font-medium text-emerald-500">Healthy</div>
                </div>
                <div className="grid gap-3 sm:grid-cols-3">
                  {['MRR $84.2k', 'Tickets 1,284', 'API 4.8M'].map((item) => (
                    <div key={item} className="rounded-2xl bg-slate-50 p-4 dark:bg-white/5">
                      <p className="text-xs text-slate-500">{item.split(' ')[0]}</p>
                      <p className="mt-1 text-xl font-semibold">{item.split(' ').slice(1).join(' ')}</p>
                    </div>
                  ))}
                </div>
                <div className="mt-4 h-56 rounded-2xl bg-gradient-to-br from-slate-950 via-indigo-950 to-emerald-900 p-5 text-white">
                  <div className="flex h-full items-end gap-2">
                    {[36, 54, 44, 72, 62, 88, 78, 94, 84, 100].map((height, index) => (
                      <motion.div
                        key={index}
                        initial={{ height: 10 }}
                        animate={{ height: `${height}%` }}
                        transition={{ delay: 0.2 + index * 0.04 }}
                        className="flex-1 rounded-t-lg bg-white/80"
                      />
                    ))}
                  </div>
                </div>
              </div>
              <motion.div animate={{ y: [0, -12, 0] }} transition={{ duration: 4, repeat: Infinity }} className="absolute -left-5 top-20 hidden rounded-2xl border border-white/70 bg-white p-4 shadow-xl dark:border-white/10 dark:bg-zinc-900 md:block">
                <p className="text-xs text-slate-500">AI automation</p>
                <p className="font-semibold">42 replies drafted</p>
              </motion.div>
              <motion.div animate={{ y: [0, 10, 0] }} transition={{ duration: 5, repeat: Infinity }} className="absolute -bottom-5 right-8 hidden rounded-2xl border border-white/70 bg-white p-4 shadow-xl dark:border-white/10 dark:bg-zinc-900 md:block">
                <p className="text-xs text-slate-500">New enterprise lead</p>
                <p className="font-semibold">$18k expansion</p>
              </motion.div>
            </motion.div>
          </div>
          <div className="mt-16 grid grid-cols-2 gap-3 text-sm text-slate-400 sm:grid-cols-5">
            {logos.map((logo) => <div key={logo} className="rounded-2xl border border-slate-200 bg-white/60 p-4 text-center font-semibold dark:border-white/10 dark:bg-white/5">{logo}</div>)}
          </div>
        </div>
      </section>
      <Sections />
      <MarketingFooter />
    </div>
  )
}

function Sections() {
  const features = [
    ['Command center', 'Monitor revenue, users, tickets, system health, and AI usage without jumping tools.', Zap],
    ['AI automation', 'Draft replies, summarize timelines, classify sentiment, and route work to the right owner.', Bot],
    ['Enterprise guardrails', 'Audit logs, API key controls, tenant isolation, and billing operations built in.', Shield]
  ] as const

  return (
    <>
      <section className="mx-auto max-w-7xl px-4 py-16 sm:px-6 lg:px-8">
        <div className="grid gap-4 md:grid-cols-3">
          {features.map(([title, description, Icon]) => (
            <div key={title} className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
              <div className="mb-5 flex h-11 w-11 items-center justify-center rounded-2xl bg-indigo-500/10 text-indigo-500"><Icon size={21} /></div>
              <h2 className="text-lg font-semibold">{title}</h2>
              <p className="mt-2 text-sm leading-6 text-slate-500 dark:text-slate-400">{description}</p>
            </div>
          ))}
        </div>
      </section>
      <section className="bg-white py-16 dark:bg-zinc-950">
        <div className="mx-auto grid max-w-7xl gap-8 px-4 sm:px-6 lg:grid-cols-3 lg:px-8">
          {['Starter', 'Growth', 'Scale'].map((plan, index) => (
            <div key={plan} className={`rounded-2xl border p-6 ${index === 1 ? 'border-indigo-500 bg-indigo-500 text-white shadow-xl shadow-indigo-500/20' : 'border-slate-200 bg-slate-50 dark:border-white/10 dark:bg-white/5'}`}>
              <h3 className="text-lg font-semibold">{plan}</h3>
              <p className="mt-3 text-4xl font-semibold">${[29, 99, 249][index]}<span className="text-sm font-normal opacity-70">/mo</span></p>
              <ul className="mt-6 space-y-3 text-sm">
                {['Unlimited tickets', 'API access', 'Billing workflows'].map((item) => <li key={item} className="flex items-center gap-2"><Check size={16} />{item}</li>)}
              </ul>
            </div>
          ))}
        </div>
      </section>
      <section className="mx-auto max-w-5xl px-4 py-16 text-center sm:px-6 lg:px-8">
        <div className="flex justify-center gap-1 text-amber-400">{Array.from({ length: 5 }).map((_, i) => <Star key={i} size={18} fill="currentColor" />)}</div>
        <p className="mt-5 text-2xl font-medium leading-10">Apex replaced three internal tools and gave our support and platform teams the same source of truth.</p>
        <p className="mt-4 text-sm text-slate-500">Maya Chen, COO at Northstar</p>
      </section>
      <section className="mx-auto max-w-4xl px-4 pb-20 sm:px-6 lg:px-8">
        {['Can we keep our backend?', 'Does it support dark mode?', 'Can we manage API keys?'].map((question) => (
          <details key={question} className="group border-t border-slate-200 py-5 dark:border-white/10">
            <summary className="flex cursor-pointer list-none items-center justify-between font-medium">{question}<ChevronDown className="transition group-open:rotate-180" size={18} /></summary>
            <p className="mt-3 text-sm text-slate-500 dark:text-slate-400">Yes. The frontend is designed around the existing API contracts and production SaaS workflows.</p>
          </details>
        ))}
      </section>
    </>
  )
}

export function SimpleMarketingPage({ title, subtitle, kind }: { title: string; subtitle: string; kind?: 'contact' | 'legal' }) {
  return (
    <div className="min-h-screen bg-[#F8FAFC] text-slate-950 dark:bg-[#09090B] dark:text-white">
      <MarketingNav />
      <main className="mx-auto max-w-5xl px-4 pb-20 pt-32 sm:px-6 lg:px-8">
        <div className="mb-8 inline-flex rounded-full bg-indigo-500/10 px-3 py-1 text-sm font-medium text-indigo-500">Apex SaaS</div>
        <h1 className="text-4xl font-semibold tracking-tight sm:text-6xl">{title}</h1>
        <p className="mt-5 max-w-2xl text-lg leading-8 text-slate-600 dark:text-slate-300">{subtitle}</p>
        <div className="mt-10 grid gap-4 md:grid-cols-3">
          {['Secure by default', 'Fast to operate', 'Built to scale'].map((item, index) => (
            <div key={item} className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
              {[Lock, Rocket, Globe2][index] && (() => {
                const Icon = [Lock, Rocket, Globe2][index]
                return <Icon className="mb-5 text-indigo-500" size={22} />
              })()}
              <h2 className="font-semibold">{item}</h2>
              <p className="mt-2 text-sm leading-6 text-slate-500 dark:text-slate-400">
                {kind === 'legal' ? 'Clear, plain-language policies for modern SaaS teams.' : 'Production-grade workflows with clean UI patterns and accessible interactions.'}
              </p>
            </div>
          ))}
        </div>
        {kind === 'contact' && (
          <div className="mt-10 rounded-2xl border border-slate-200 bg-white p-6 dark:border-white/10 dark:bg-zinc-900">
            <div className="flex items-center gap-3 text-slate-600 dark:text-slate-300"><Mail size={18} /> hello@apex-saas.example</div>
          </div>
        )}
      </main>
      <MarketingFooter />
    </div>
  )
}
