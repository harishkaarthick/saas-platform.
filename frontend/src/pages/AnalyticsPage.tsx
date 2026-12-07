import { useEffect, useMemo, useRef, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis
} from 'recharts'
import {
  Activity,
  BarChart3,
  Clock,
  CreditCard,
  Database,
  DollarSign,
  Download,
  Gauge,
  Globe2,
  LifeBuoy,
  Loader2,
  Monitor,
  RefreshCcw,
  Server,
  CheckCircle2,
  Timer,
  TrendingDown,
  TrendingUp,
  UserPlus,
  Users,
  Zap,
  LayoutGrid,
  GripVertical,
  Eye,
  EyeOff,
  RotateCcw,
  Maximize2,
  Minimize2,
  Sparkles,
  AlertTriangle,
  Lightbulb
} from 'lucide-react'
import { DrillDownTable, EmptyState, ErrorState, PageHeader, SkeletonPanel, StatCard } from '@/components/common'
import {
  analyticsApi,
  AnalyticsDashboardResponse,
  AnalyticsExportFormat,
  AnalyticsExportReport,
  AnalyticsRangeKey,
  AnalyticsRangeParams,
  AdvancedAnalyticsResponse,
  RevenueDayDetail,
  ActiveUserRecord,
  UserProfileDetail,
  ApiEndpointSummary,
  ApiRequestPage,
  MonthlyRevenuePoint,
  InvoicePage,
  InvoiceDetail,
  InvoiceSortBy,
  InvoiceSortDir,
  PaymentRecord,
  RealtimeTick,
  openAnalyticsStream,
  OverviewStats,
  WidgetLayoutItem,
  AnalyticsInsight,
  ForecastMetric,
  ForecastResponse
} from '@/lib/api'

function activeChartLabel(state: unknown): string | null {
  if (!state || typeof state !== 'object' || !('activeLabel' in state)) return null
  const label = (state as { activeLabel?: unknown }).activeLabel
  return typeof label === 'string' || typeof label === 'number' ? String(label) : null
}
import { ChevronRight, Pause, Play, Radio, X } from 'lucide-react'

const EXPORT_REPORTS: { key: AnalyticsExportReport; label: string }[] = [
  { key: 'dashboard', label: 'Dashboard Overview' },
  { key: 'revenue', label: 'Revenue' },
  { key: 'users', label: 'Users' },
  { key: 'api-usage', label: 'API Usage' },
  { key: 'logins', label: 'Login Activity' },
  { key: 'tickets', label: 'Ticket Analytics' },
  { key: 'advanced', label: 'Advanced Analytics' }
]

const EXPORT_FORMATS: { key: AnalyticsExportFormat; label: string }[] = [
  { key: 'csv', label: 'CSV' },
  { key: 'xlsx', label: 'Excel (.xlsx)' },
  { key: 'pdf', label: 'PDF' }
]

const RANGE_OPTIONS: { key: AnalyticsRangeKey; label: string }[] = [
  { key: 'TODAY', label: 'Today' },
  { key: 'YESTERDAY', label: 'Yesterday' },
  { key: 'LAST_7_DAYS', label: 'Last 7 Days' },
  { key: 'LAST_30_DAYS', label: 'Last 30 Days' },
  { key: 'LAST_90_DAYS', label: 'Last 90 Days' },
  { key: 'CUSTOM', label: 'Custom Range' }
]

const FORECAST_METRIC_OPTIONS: { key: ForecastMetric; label: string }[] = [
  { key: 'REVENUE', label: 'Revenue' },
  { key: 'USERS', label: 'User Growth' },
  { key: 'API_USAGE', label: 'API Usage' },
  { key: 'SUBSCRIPTIONS', label: 'Subscriptions' },
  { key: 'STORAGE', label: 'Storage' }
]

const FORECAST_HORIZON_OPTIONS = [7, 14, 30]

// ==================================================
// Dashboard customization: hide/show, reorder, resize widgets
// ==================================================

const WIDGET_DEFS: { id: string; label: string }[] = [
  { id: 'insights', label: 'AI Insights' },
  { id: 'overview', label: 'Overview KPIs' },
  { id: 'charts', label: 'Trend Charts' },
  { id: 'forecast', label: 'Forecasting' },
  { id: 'tables', label: 'Detail Tables' },
  { id: 'advanced', label: 'Advanced Analytics' }
]

function defaultLayout(): WidgetLayoutItem[] {
  return WIDGET_DEFS.map((widget, index) => ({
    id: widget.id,
    visible: true,
    order: index,
    size: 'full'
  }))
}

// Reconciles a saved layout with the current widget registry: keeps the
// user's visibility/order/size choices for widgets that still exist, and
// appends any newly-introduced widget (or drops any removed one) so a
// stale saved layout never hides functionality.
function mergeLayout(saved: WidgetLayoutItem[] | undefined): WidgetLayoutItem[] {
  if (!saved || saved.length === 0) return defaultLayout()
  const knownIds = new Set(WIDGET_DEFS.map((w) => w.id))
  const savedIds = new Set(saved.map((w) => w.id))
  const kept = saved.filter((w) => knownIds.has(w.id))
  const missing = WIDGET_DEFS.filter((w) => !savedIds.has(w.id)).map((w, i) => ({
    id: w.id,
    visible: true,
    order: kept.length + i,
    size: 'full' as const
  }))
  return [...kept, ...missing].sort((a, b) => a.order - b.order)
}

function useDashboardLayout() {
  const queryClient = useQueryClient()
  const { data, isLoading } = useQuery({
    queryKey: ['analytics-dashboard-layout'],
    queryFn: analyticsApi.getDashboardLayout,
    staleTime: 60_000
  })

  const layout = useMemo(() => mergeLayout(data?.layout), [data])

  const saveMutation = useMutation({
    mutationFn: (next: WidgetLayoutItem[]) => analyticsApi.saveDashboardLayout(next),
    onSuccess: (res) => queryClient.setQueryData(['analytics-dashboard-layout'], res)
  })

  const resetMutation = useMutation({
    mutationFn: () => analyticsApi.resetDashboardLayout(),
    onSuccess: () => queryClient.setQueryData(['analytics-dashboard-layout'], { layout: [], isDefault: true })
  })

  return {
    layout,
    isLoading,
    save: saveMutation.mutateAsync,
    isSaving: saveMutation.isPending,
    reset: resetMutation.mutateAsync,
    isResetting: resetMutation.isPending
  }
}

function todayIso() {
  return new Date().toISOString().slice(0, 10)
}

function DashboardCustomizer({
  layout,
  onSave,
  onReset,
  isSaving,
  isResetting
}: {
  layout: WidgetLayoutItem[]
  onSave: (layout: WidgetLayoutItem[]) => Promise<unknown>
  onReset: () => Promise<unknown>
  isSaving: boolean
  isResetting: boolean
}) {
  const [open, setOpen] = useState(false)
  const [draft, setDraft] = useState<WidgetLayoutItem[]>(layout)
  const dragIndex = useRef<number | null>(null)
  const panelRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (open) setDraft(layout)
  }, [open, layout])

  useEffect(() => {
    if (!open) return
    function handleClickOutside(event: MouseEvent) {
      if (panelRef.current && !panelRef.current.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [open])

  function labelFor(id: string) {
    return WIDGET_DEFS.find((w) => w.id === id)?.label ?? id
  }

  function reorder(from: number, to: number) {
    setDraft((current) => {
      const next = [...current]
      const [moved] = next.splice(from, 1)
      next.splice(to, 0, moved)
      return next.map((item, index) => ({ ...item, order: index }))
    })
  }

  function toggleVisible(id: string) {
    setDraft((current) => current.map((item) => (item.id === id ? { ...item, visible: !item.visible } : item)))
  }

  function toggleSize(id: string) {
    setDraft((current) =>
      current.map((item) => (item.id === id ? { ...item, size: item.size === 'full' ? 'half' : 'full' } : item))
    )
  }

  const hasChanges = JSON.stringify(draft) !== JSON.stringify(layout)

  return (
    <div className="relative" ref={panelRef}>
      <button
        onClick={() => setOpen((v) => !v)}
        className="flex items-center gap-1.5 rounded-2xl border border-slate-200 bg-white px-3.5 py-2 text-sm font-medium text-slate-600 transition-colors hover:border-slate-300 dark:border-white/10 dark:bg-zinc-900 dark:text-slate-300"
      >
        <LayoutGrid className="h-4 w-4" />
        Customize
      </button>

      {open && (
        <div className="absolute right-0 z-20 mt-2 w-80 rounded-2xl border border-slate-200 bg-white p-3 shadow-lg dark:border-white/10 dark:bg-zinc-900">
          <p className="mb-2 px-1 text-xs font-medium uppercase tracking-wide text-slate-400">
            Dashboard widgets
          </p>
          <ul className="space-y-1.5">
            {draft
              .slice()
              .sort((a, b) => a.order - b.order)
              .map((item, index) => (
                <li
                  key={item.id}
                  draggable
                  onDragStart={() => (dragIndex.current = index)}
                  onDragOver={(e) => e.preventDefault()}
                  onDrop={() => {
                    if (dragIndex.current !== null && dragIndex.current !== index) {
                      reorder(dragIndex.current, index)
                    }
                    dragIndex.current = null
                  }}
                  className={`flex items-center gap-2 rounded-xl border border-slate-100 bg-slate-50 px-2 py-2 text-sm dark:border-white/5 dark:bg-zinc-950 ${
                    item.visible ? '' : 'opacity-50'
                  }`}
                >
                  <GripVertical className="h-4 w-4 shrink-0 cursor-grab text-slate-400" />
                  <span className="flex-1 truncate text-slate-700 dark:text-slate-200">{labelFor(item.id)}</span>
                  <button
                    onClick={() => toggleSize(item.id)}
                    title={item.size === 'full' ? 'Set to half width' : 'Set to full width'}
                    className="rounded-lg p-1 text-slate-400 hover:bg-slate-200 dark:hover:bg-white/10"
                  >
                    {item.size === 'full' ? <Minimize2 className="h-3.5 w-3.5" /> : <Maximize2 className="h-3.5 w-3.5" />}
                  </button>
                  <button
                    onClick={() => toggleVisible(item.id)}
                    title={item.visible ? 'Hide widget' : 'Show widget'}
                    className="rounded-lg p-1 text-slate-400 hover:bg-slate-200 dark:hover:bg-white/10"
                  >
                    {item.visible ? <Eye className="h-3.5 w-3.5" /> : <EyeOff className="h-3.5 w-3.5" />}
                  </button>
                </li>
              ))}
          </ul>

          <div className="mt-3 flex items-center justify-between gap-2 border-t border-slate-100 pt-3 dark:border-white/5">
            <button
              onClick={() => onReset()}
              disabled={isResetting}
              className="flex items-center gap-1 text-xs font-medium text-slate-500 hover:text-slate-700 disabled:opacity-50 dark:text-slate-400 dark:hover:text-slate-200"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Reset layout
            </button>
            <button
              onClick={async () => {
                await onSave(draft)
                setOpen(false)
              }}
              disabled={isSaving || !hasChanges}
              className="rounded-xl bg-primary-500 px-3 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-primary-600 disabled:cursor-not-allowed disabled:opacity-50"
            >
              {isSaving ? 'Saving…' : 'Save'}
            </button>
          </div>
        </div>
      )}
    </div>
  )
}

const INSIGHT_STYLES: Record<
  AnalyticsInsight['type'],
  { icon: typeof TrendingUp; badge: string; iconClass: string }
> = {
  POSITIVE: { icon: TrendingUp, badge: 'bg-emerald-50 text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-400', iconClass: 'text-emerald-500' },
  NEGATIVE: { icon: TrendingDown, badge: 'bg-rose-50 text-rose-700 dark:bg-rose-500/10 dark:text-rose-400', iconClass: 'text-rose-500' },
  WARNING: { icon: AlertTriangle, badge: 'bg-amber-50 text-amber-700 dark:bg-amber-500/10 dark:text-amber-400', iconClass: 'text-amber-500' },
  RECOMMENDATION: { icon: Lightbulb, badge: 'bg-primary-50 text-primary-700 dark:bg-primary-500/10 dark:text-primary-400', iconClass: 'text-primary-500' }
}

function InsightsSection({ rangeParams, enabled }: { rangeParams: AnalyticsRangeParams; enabled: boolean }) {
  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ['analytics-insights', rangeParams],
    queryFn: async () => analyticsApi.insights(rangeParams),
    enabled,
    staleTime: 60_000
  })

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
      <div className="mb-4 flex items-center gap-2">
        <Sparkles className="h-5 w-5 text-primary-500" />
        <h3 className="text-base font-semibold text-slate-900 dark:text-white">AI Insights</h3>
      </div>

      {isLoading && (
        <div className="grid gap-3 md:grid-cols-2">
          {Array.from({ length: 4 }).map((_, i) => (
            <SkeletonPanel key={i} rows={2} />
          ))}
        </div>
      )}

      {!isLoading && isError && <ErrorState onRetry={() => refetch()} />}

      {!isLoading && !isError && data && data.insights.length === 0 && (
        <EmptyState
          title="No insights yet"
          description="Not enough data yet to generate insights for this range."
        />
      )}

      {!isLoading && !isError && data && data.insights.length > 0 && (
        <div className="grid gap-3 md:grid-cols-2">
          {data.insights.map((insight, index) => {
            const style = INSIGHT_STYLES[insight.type]
            const Icon = style.icon
            return (
              <div
                key={index}
                className="flex gap-3 rounded-xl border border-slate-100 bg-slate-50 p-3.5 dark:border-white/5 dark:bg-zinc-950"
              >
                <div className={`mt-0.5 shrink-0 ${style.iconClass}`}>
                  <Icon className="h-4.5 w-4.5" />
                </div>
                <div className="min-w-0">
                  <div className="mb-1 flex flex-wrap items-center gap-2">
                    <p className="text-sm font-semibold text-slate-800 dark:text-slate-100">{insight.title}</p>
                    <span className={`rounded-full px-2 py-0.5 text-[10px] font-medium uppercase tracking-wide ${style.badge}`}>
                      {insight.category}
                    </span>
                  </div>
                  <p className="text-sm text-slate-500 dark:text-slate-400">{insight.description}</p>
                </div>
              </div>
            )
          })}
        </div>
      )}
    </section>
  )
}

function formatForecastValue(metric: ForecastMetric, value: number) {
  if (metric === 'REVENUE') return formatCurrency(value)
  if (metric === 'STORAGE') return formatBytes(value)
  return Math.round(value).toLocaleString()
}

function ForecastSection({ rangeParams, enabled }: { rangeParams: AnalyticsRangeParams; enabled: boolean }) {
  const [metric, setMetric] = useState<ForecastMetric>('REVENUE')
  const [horizon, setHorizon] = useState(14)

  const { data, isLoading, isError, refetch, isFetching } = useQuery<ForecastResponse>({
    queryKey: ['analytics-forecast', rangeParams, metric, horizon],
    queryFn: async () => analyticsApi.forecast(rangeParams, metric, horizon),
    enabled,
    staleTime: 60_000
  })

  const chartData = useMemo(() => {
    if (!data) return []
    const historyPoints = data.history.map((p) => ({
      date: p.date,
      actual: p.value,
      predicted: null as number | null,
      bandBase: null as number | null,
      bandRange: null as number | null
    }))
    // Bridge the chart visually by anchoring the forecast line/band to the last actual point.
    if (historyPoints.length > 0 && data.forecast.length > 0) {
      const last = historyPoints[historyPoints.length - 1]
      last.predicted = last.actual
      last.bandBase = last.actual
      last.bandRange = 0
    }
    const forecastPoints = data.forecast.map((p) => ({
      date: p.date,
      actual: null as number | null,
      predicted: p.predicted,
      bandBase: p.lowerBound,
      bandRange: Math.max(0, p.upperBound - p.lowerBound)
    }))
    return [...historyPoints, ...forecastPoints]
  }, [data])

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <TrendingUp className="h-5 w-5 text-primary-500" />
          <h3 className="text-base font-semibold text-slate-900 dark:text-white">Forecasting</h3>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex overflow-hidden rounded-xl border border-slate-200 dark:border-white/10">
            {FORECAST_METRIC_OPTIONS.map((option) => (
              <button
                key={option.key}
                onClick={() => setMetric(option.key)}
                className={`px-3 py-1.5 text-xs font-medium transition-colors ${
                  metric === option.key
                    ? 'bg-primary-500 text-white'
                    : 'bg-white text-slate-600 hover:bg-slate-50 dark:bg-zinc-900 dark:text-slate-300 dark:hover:bg-white/5'
                }`}
              >
                {option.label}
              </button>
            ))}
          </div>
          <div className="flex overflow-hidden rounded-xl border border-slate-200 dark:border-white/10">
            {FORECAST_HORIZON_OPTIONS.map((days) => (
              <button
                key={days}
                onClick={() => setHorizon(days)}
                className={`px-3 py-1.5 text-xs font-medium transition-colors ${
                  horizon === days
                    ? 'bg-primary-500 text-white'
                    : 'bg-white text-slate-600 hover:bg-slate-50 dark:bg-zinc-900 dark:text-slate-300 dark:hover:bg-white/5'
                }`}
              >
                {days}d
              </button>
            ))}
          </div>
        </div>
      </div>

      {isLoading && <SkeletonPanel rows={6} />}
      {!isLoading && isError && <ErrorState onRetry={() => refetch()} />}

      {!isLoading && !isError && data?.insufficientData && (
        <EmptyState
          title="Not enough history yet"
          description="Choose a longer date range to unlock a forecast for this metric."
        />
      )}

      {!isLoading && !isError && data && !data.insufficientData && (
        <>
          <div className="mb-3 flex flex-wrap items-center gap-4 text-xs text-slate-500 dark:text-slate-400">
            <span>
              Trend: <strong className="text-slate-700 dark:text-slate-200">{data.trendPerDay >= 0 ? '+' : ''}{formatForecastValue(metric, data.trendPerDay)}</strong> / day
            </span>
            <span>Confidence: {data.confidenceLevelPct}%</span>
            {isFetching && <span>Updating…</span>}
          </div>
          <ResponsiveContainer width="100%" height={280}>
            <ComposedChart data={chartData}>
              <CartesianGrid strokeDasharray="3 3" className="stroke-slate-100 dark:stroke-white/5" />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} minTickGap={24} />
              <YAxis tick={{ fontSize: 11 }} tickFormatter={(v) => formatForecastValue(metric, v)} width={70} />
              <Tooltip
                formatter={(value: number, name: string) => [
                  formatForecastValue(metric, value),
                  name === 'actual' ? 'Actual' : name === 'predicted' ? 'Forecast' : name
                ]}
              />
              <Legend
                formatter={(value) =>
                  value === 'actual' ? 'Actual' : value === 'predicted' ? 'Forecast' : value === 'bandRange' ? 'Confidence range' : value
                }
              />
              <Area dataKey="bandBase" stackId="band" stroke="none" fill="transparent" legendType="none" />
              <Area
                dataKey="bandRange"
                stackId="band"
                stroke="none"
                fill="currentColor"
                className="text-primary-200 dark:text-primary-500/20"
                name="bandRange"
              />
              <Line type="monotone" dataKey="actual" stroke="rgb(var(--primary))" strokeWidth={2} dot={false} name="actual" />
              <Line
                type="monotone"
                dataKey="predicted"
                stroke="rgb(var(--primary))"
                strokeWidth={2}
                strokeDasharray="5 4"
                dot={false}
                name="predicted"
              />
            </ComposedChart>
          </ResponsiveContainer>
        </>
      )}
    </section>
  )
}

function formatCurrency(value: number | null | undefined) {
  return `$${(value ?? 0).toLocaleString(undefined, { maximumFractionDigits: 0 })}`
}

function formatBytes(bytes: number | null | undefined) {
  if (!bytes) return '0 B'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let value = bytes
  let unitIndex = 0
  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024
    unitIndex += 1
  }
  return `${value.toFixed(1)} ${units[unitIndex]}`
}

function formatMinutes(value: number | null | undefined) {
  if (value === null || value === undefined) return 'No data'
  if (value < 60) return `${value.toFixed(0)} min`
  return `${(value / 60).toFixed(1)} hr`
}

function formatPct(value: number | null | undefined) {
  const v = value ?? 0
  const sign = v > 0 ? '+' : ''
  return `${sign}${v.toFixed(1)}%`
}

function trendTone(value: number | null | undefined): 'emerald' | 'rose' | 'primary' {
  if (value === null || value === undefined || value === 0) return 'primary'
  return value > 0 ? 'emerald' : 'rose'
}

export type DrillView =
  | { kind: 'revenue-overview' }
  | { kind: 'revenue-month'; month: string }
  | { kind: 'revenue-day'; date: string }
  | { kind: 'revenue-invoices'; date: string }
  | { kind: 'invoice-detail'; invoiceId: string; description?: string }
  | { kind: 'users-day'; date: string }
  | { kind: 'user-profile'; userId: string; email?: string }
  | { kind: 'api-endpoints' }
  | { kind: 'api-requests'; endpoint: string; method: string }

export type AutoRefreshInterval = 'OFF' | '30s' | '1m' | '5m'

const AUTO_REFRESH_MS: Record<AutoRefreshInterval, number | false> = {
  OFF: false,
  '30s': 30_000,
  '1m': 60_000,
  '5m': 5 * 60_000
}

export default function AnalyticsPage() {
  const [range, setRange] = useState<AnalyticsRangeKey>('LAST_30_DAYS')
  const [customFrom, setCustomFrom] = useState(todayIso())
  const [customTo, setCustomTo] = useState(todayIso())
  const [drillStack, setDrillStack] = useState<DrillView[]>([])
  const [autoRefresh, setAutoRefresh] = useState<AutoRefreshInterval>('OFF')
  const [live, setLive] = useState(false)
  const [paused, setPaused] = useState(false)
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null)
  const [liveOverview, setLiveOverview] = useState<RealtimeTick['overview'] | null>(null)
  const { layout: widgetLayout, save: saveLayout, isSaving: isSavingLayout, reset: resetLayout, isResetting: isResettingLayout } =
    useDashboardLayout()

  function pushDrill(view: DrillView) {
    setDrillStack((stack) => [...stack, view])
  }
  function popDrill() {
    setDrillStack((stack) => stack.slice(0, -1))
  }
  function closeDrill() {
    setDrillStack([])
  }

  const rangeParams = useMemo(
    () => ({
      range,
      from: range === 'CUSTOM' ? customFrom : undefined,
      to: range === 'CUSTOM' ? customTo : undefined
    }),
    [range, customFrom, customTo]
  )

  const isCustomIncomplete = range === 'CUSTOM' && (!customFrom || !customTo)

  const { data, isLoading, isFetching, isError, refetch } = useQuery<AnalyticsDashboardResponse>({
    queryKey: ['analytics-dashboard', rangeParams],
    queryFn: async () => analyticsApi.dashboard(rangeParams),
    enabled: !isCustomIncomplete,
    staleTime: 30_000,
    refetchInterval: !paused ? AUTO_REFRESH_MS[autoRefresh] : false
  })

  // Real-time dashboard: a live SSE connection pushes a fresh overview
  // snapshot every ~15s. Pausing closes the connection; changing the date
  // range re-subscribes with the new window.
  useEffect(() => {
    if (isCustomIncomplete || paused) {
      setLive(false)
      return
    }
    setLive(false)
    const close = openAnalyticsStream(rangeParams, {
      onOpen: () => setLive(true),
      onClose: () => setLive(false),
      onTick: (tick) => {
        setLiveOverview(tick.overview)
        setLastUpdated(new Date(tick.timestamp))
      }
    })
    return () => {
      close()
      setLive(false)
    }
  }, [rangeParams, isCustomIncomplete, paused])

  return (
    <div className="space-y-6">
      <PageHeader
        eyebrow="Insights"
        title="Analytics"
        description="Growth, revenue, usage, and support performance for your workspace, computed live from your data."
        actions={
          <div className="flex flex-wrap items-center gap-2">
            {RANGE_OPTIONS.map((option) => (
              <button
                key={option.key}
                onClick={() => setRange(option.key)}
                className={`rounded-2xl border px-3.5 py-2 text-sm font-medium transition-colors ${
                  range === option.key
                    ? 'border-primary-500 bg-primary-500 text-white'
                    : 'border-slate-200 bg-white text-slate-600 hover:border-slate-300 dark:border-white/10 dark:bg-zinc-900 dark:text-slate-300'
                }`}
              >
                {option.label}
              </button>
            ))}
            <ExportMenu rangeParams={rangeParams} disabled={isCustomIncomplete} />
            <DashboardCustomizer
              layout={widgetLayout}
              onSave={saveLayout}
              onReset={resetLayout}
              isSaving={isSavingLayout}
              isResetting={isResettingLayout}
            />
          </div>
        }
      />

      <RealtimeBar
        live={live}
        paused={paused}
        onTogglePaused={() => setPaused((p) => !p)}
        autoRefresh={autoRefresh}
        onAutoRefreshChange={setAutoRefresh}
        lastUpdated={lastUpdated}
        onManualRefresh={() => refetch()}
        isFetching={isFetching}
        liveOverview={liveOverview}
      />

      {range === 'CUSTOM' && (
        <div className="flex flex-wrap items-center gap-3 rounded-2xl border border-slate-200 bg-white p-4 dark:border-white/10 dark:bg-zinc-900">
          <label className="flex items-center gap-2 text-sm text-slate-600 dark:text-slate-300">
            From
            <input
              type="date"
              value={customFrom}
              max={customTo}
              onChange={(event) => setCustomFrom(event.target.value)}
              className="rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-sm dark:border-white/10 dark:bg-zinc-950"
            />
          </label>
          <label className="flex items-center gap-2 text-sm text-slate-600 dark:text-slate-300">
            To
            <input
              type="date"
              value={customTo}
              min={customFrom}
              max={todayIso()}
              onChange={(event) => setCustomTo(event.target.value)}
              className="rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-sm dark:border-white/10 dark:bg-zinc-950"
            />
          </label>
          {isFetching && <span className="text-xs text-slate-400">Updating…</span>}
        </div>
      )}

      {isLoading && (
        <div className="space-y-4">
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
            {Array.from({ length: 8 }).map((_, i) => (
              <SkeletonPanel key={i} rows={2} />
            ))}
          </div>
          <div className="grid gap-4 xl:grid-cols-2">
            <SkeletonPanel rows={6} />
            <SkeletonPanel rows={6} />
          </div>
        </div>
      )}

      {!isLoading && isError && <ErrorState onRetry={() => refetch()} />}

      {!isLoading && !isError && data && (
        <div className="grid grid-cols-1 gap-6 xl:grid-cols-2">
          {widgetLayout
            .filter((w) => w.visible)
            .sort((a, b) => a.order - b.order)
            .map((widget) => (
              <div key={widget.id} className={widget.size === 'full' ? 'xl:col-span-2' : ''}>
                {widget.id === 'insights' && (
                  <InsightsSection rangeParams={rangeParams} enabled={!isCustomIncomplete} />
                )}
                {widget.id === 'overview' && <OverviewSection data={data} />}
                {widget.id === 'charts' && <ChartsSection data={data} onDrill={pushDrill} />}
                {widget.id === 'forecast' && (
                  <ForecastSection rangeParams={rangeParams} enabled={!isCustomIncomplete} />
                )}
                {widget.id === 'tables' && <TablesSection data={data} onDrill={pushDrill} />}
                {widget.id === 'advanced' && (
                  <AdvancedAnalyticsSection rangeParams={rangeParams} enabled={!isCustomIncomplete} />
                )}
              </div>
            ))}
        </div>
      )}

      <DrillDownDrawer stack={drillStack} rangeParams={rangeParams} onPush={pushDrill} onPop={popDrill} onClose={closeDrill} />
    </div>
  )
}

const AUTO_REFRESH_OPTIONS: { key: AutoRefreshInterval; label: string }[] = [
  { key: 'OFF', label: 'Off' },
  { key: '30s', label: '30 seconds' },
  { key: '1m', label: '1 minute' },
  { key: '5m', label: '5 minutes' }
]

function timeAgo(date: Date | null) {
  if (!date) return 'never'
  const seconds = Math.max(0, Math.round((Date.now() - date.getTime()) / 1000))
  if (seconds < 5) return 'just now'
  if (seconds < 60) return `${seconds}s ago`
  const minutes = Math.round(seconds / 60)
  if (minutes < 60) return `${minutes}m ago`
  return date.toLocaleTimeString()
}

function RealtimeBar({
  live,
  paused,
  onTogglePaused,
  autoRefresh,
  onAutoRefreshChange,
  lastUpdated,
  onManualRefresh,
  isFetching,
  liveOverview
}: {
  live: boolean
  paused: boolean
  onTogglePaused: () => void
  autoRefresh: AutoRefreshInterval
  onAutoRefreshChange: (value: AutoRefreshInterval) => void
  lastUpdated: Date | null
  onManualRefresh: () => void
  isFetching: boolean
  liveOverview: OverviewStats | null
}) {
  const [, forceTick] = useState(0)

  // Re-render periodically so the "Xs ago" label stays fresh without a full data refetch.
  useEffect(() => {
    const id = setInterval(() => forceTick((n) => n + 1), 1000)
    return () => clearInterval(id)
  }, [])

  const connected = live && !paused

  return (
    <div className="flex flex-wrap items-center gap-3 rounded-2xl border border-slate-200 bg-white px-4 py-3 text-sm dark:border-white/10 dark:bg-zinc-900">
      <span
        className={`flex items-center gap-1.5 rounded-full px-2.5 py-1 text-xs font-semibold ${
          connected
            ? 'bg-emerald-100 text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-400'
            : 'bg-slate-100 text-slate-500 dark:bg-white/5 dark:text-slate-400'
        }`}
      >
        <Radio size={12} className={connected ? 'animate-pulse' : ''} />
        {paused ? 'Paused' : connected ? 'Live' : 'Connecting…'}
      </span>

      <span className="text-slate-500 dark:text-slate-400">
        Updated {timeAgo(lastUpdated)}
        {liveOverview && connected && (
          <span className="ml-2 hidden text-slate-400 sm:inline">
            · {liveOverview.activeUsers.toLocaleString()} active · {formatCurrency(liveOverview.totalRevenue)} revenue
          </span>
        )}
      </span>

      <div className="ml-auto flex items-center gap-2">
        <label className="flex items-center gap-2 text-slate-500 dark:text-slate-400">
          Auto-refresh
          <select
            value={autoRefresh}
            onChange={(event) => onAutoRefreshChange(event.target.value as AutoRefreshInterval)}
            className="rounded-xl border border-slate-200 bg-white px-2 py-1 text-sm dark:border-white/10 dark:bg-zinc-950"
          >
            {AUTO_REFRESH_OPTIONS.map((option) => (
              <option key={option.key} value={option.key}>
                {option.label}
              </option>
            ))}
          </select>
        </label>

        <button
          onClick={onTogglePaused}
          className="flex items-center gap-1.5 rounded-xl border border-slate-200 px-3 py-1.5 font-medium text-slate-600 hover:border-slate-300 dark:border-white/10 dark:text-slate-300"
        >
          {paused ? <Play size={14} /> : <Pause size={14} />}
          {paused ? 'Resume' : 'Pause'}
        </button>

        <button
          onClick={onManualRefresh}
          disabled={isFetching}
          className="flex items-center gap-1.5 rounded-xl border border-slate-200 px-3 py-1.5 font-medium text-slate-600 hover:border-slate-300 disabled:opacity-50 dark:border-white/10 dark:text-slate-300"
        >
          {isFetching ? <Loader2 size={14} className="animate-spin" /> : <RefreshCcw size={14} />}
          Refresh
        </button>
      </div>
    </div>
  )
}

function ExportMenu({
  rangeParams,
  disabled
}: {
  rangeParams: { range: AnalyticsRangeKey; from?: string; to?: string }
  disabled?: boolean
}) {
  const [open, setOpen] = useState(false)
  const [report, setReport] = useState<AnalyticsExportReport>('dashboard')
  const [pendingFormat, setPendingFormat] = useState<AnalyticsExportFormat | null>(null)
  const [error, setError] = useState<string | null>(null)
  const menuRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    function handleClickOutside(event: MouseEvent) {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [])

  async function handleExport(format: AnalyticsExportFormat) {
    setError(null)
    setPendingFormat(format)
    try {
      await analyticsApi.export(report, format, rangeParams)
    } catch {
      setError('Export failed. Please try again.')
    } finally {
      setPendingFormat(null)
    }
  }

  const isExporting = pendingFormat !== null

  return (
    <div className="relative" ref={menuRef}>
      <button
        onClick={() => setOpen((v) => !v)}
        disabled={disabled}
        className="flex items-center gap-2 rounded-2xl border border-slate-200 bg-white px-3.5 py-2 text-sm font-medium text-slate-600 transition-colors hover:border-slate-300 disabled:cursor-not-allowed disabled:opacity-50 dark:border-white/10 dark:bg-zinc-900 dark:text-slate-300"
      >
        {isExporting ? <Loader2 size={16} className="animate-spin" /> : <Download size={16} />}
        Export
      </button>

      {open && (
        <div className="absolute right-0 z-20 mt-2 w-64 rounded-2xl border border-slate-200 bg-white p-3 shadow-lg dark:border-white/10 dark:bg-zinc-900">
          <p className="mb-2 px-1 text-xs font-semibold uppercase tracking-wide text-slate-400">Report</p>
          <select
            value={report}
            onChange={(event) => setReport(event.target.value as AnalyticsExportReport)}
            className="mb-3 w-full rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-950"
          >
            {EXPORT_REPORTS.map((option) => (
              <option key={option.key} value={option.key}>
                {option.label}
              </option>
            ))}
          </select>

          <p className="mb-2 px-1 text-xs font-semibold uppercase tracking-wide text-slate-400">Format</p>
          <div className="flex flex-col gap-1.5">
            {EXPORT_FORMATS.map((option) => (
              <button
                key={option.key}
                onClick={() => handleExport(option.key)}
                disabled={isExporting}
                className="flex items-center justify-between rounded-xl px-3 py-2 text-left text-sm text-slate-600 transition-colors hover:bg-slate-100 disabled:cursor-not-allowed disabled:opacity-50 dark:text-slate-300 dark:hover:bg-white/5"
              >
                {option.label}
                {pendingFormat === option.key && <Loader2 size={14} className="animate-spin" />}
              </button>
            ))}
          </div>

          {error && <p className="mt-2 px-1 text-xs text-rose-500">{error}</p>}
        </div>
      )}
    </div>
  )
}

function drillLabel(view: DrillView): string {
  switch (view.kind) {
    case 'revenue-overview':
      return 'Revenue Overview'
    case 'revenue-month':
      return new Date(`${view.month}-01`).toLocaleDateString(undefined, { month: 'long', year: 'numeric' })
    case 'revenue-day':
      return new Date(view.date).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' })
    case 'revenue-invoices':
      return 'Invoices'
    case 'invoice-detail':
      return view.description ?? 'Invoice'
    case 'users-day':
      return new Date(view.date).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' })
    case 'user-profile':
      return view.email ?? 'User'
    case 'api-endpoints':
      return 'Endpoints'
    case 'api-requests':
      return `${view.method} ${view.endpoint}`
  }
}

function DrillDownDrawer({
  stack,
  rangeParams,
  onPush,
  onPop,
  onClose
}: {
  stack: DrillView[]
  rangeParams: AnalyticsRangeParams
  onPush: (view: DrillView) => void
  onPop: () => void
  onClose: () => void
}) {
  if (stack.length === 0) return null
  const current = stack[stack.length - 1]

  return (
    <div className="fixed inset-0 z-40 flex justify-end">
      <div className="absolute inset-0 bg-black/30" onClick={onClose} />
      <div className="relative flex h-full w-full max-w-xl flex-col overflow-y-auto border-l border-slate-200 bg-white p-6 shadow-2xl dark:border-white/10 dark:bg-zinc-950">
        <div className="mb-4 flex items-center justify-between gap-2">
          <div className="flex flex-wrap items-center gap-1 text-sm text-slate-500 dark:text-slate-400">
            <button onClick={onClose} className="font-medium text-slate-700 hover:underline dark:text-slate-200">
              Analytics
            </button>
            {stack.map((view, i) => (
              <span key={i} className="flex items-center gap-1">
                <ChevronRight size={14} />
                {i === stack.length - 1 ? (
                  <span className="font-medium text-slate-900 dark:text-white">{drillLabel(view)}</span>
                ) : (
                  <button
                    onClick={() => onPop()}
                    className="hover:underline"
                  >
                    {drillLabel(view)}
                  </button>
                )}
              </span>
            ))}
          </div>
          <button onClick={onClose} className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 dark:hover:bg-white/10">
            <X size={18} />
          </button>
        </div>

        {current.kind === 'revenue-overview' && (
          <RevenueOverviewView rangeParams={rangeParams} onSelectMonth={(month) => onPush({ kind: 'revenue-month', month })} />
        )}
        {current.kind === 'revenue-month' && (
          <RevenueMonthView month={current.month} onSelectDay={(date) => onPush({ kind: 'revenue-day', date })} />
        )}
        {current.kind === 'revenue-day' && (
          <RevenueDayView date={current.date} onViewInvoices={(date) => onPush({ kind: 'revenue-invoices', date })} />
        )}
        {current.kind === 'revenue-invoices' && (
          <RevenueInvoicesView
            date={current.date}
            onSelectInvoice={(invoiceId, description) => onPush({ kind: 'invoice-detail', invoiceId, description })}
          />
        )}
        {current.kind === 'invoice-detail' && <InvoiceDetailView invoiceId={current.invoiceId} />}
        {current.kind === 'users-day' && (
          <UsersDayView date={current.date} onSelectUser={(userId, email) => onPush({ kind: 'user-profile', userId, email })} />
        )}
        {current.kind === 'user-profile' && <UserProfileView userId={current.userId} rangeParams={rangeParams} />}
        {current.kind === 'api-endpoints' && (
          <ApiEndpointsView
            rangeParams={rangeParams}
            onSelectEndpoint={(endpoint, method) => onPush({ kind: 'api-requests', endpoint, method })}
          />
        )}
        {current.kind === 'api-requests' && (
          <ApiRequestsView endpoint={current.endpoint} method={current.method} rangeParams={rangeParams} />
        )}
      </div>
    </div>
  )
}

function DrillPanelState({ isLoading, isError, isEmpty, emptyLabel }: { isLoading: boolean; isError: boolean; isEmpty?: boolean; emptyLabel?: string }) {
  if (isLoading) return <SkeletonPanel rows={5} />
  if (isError) return <ErrorState onRetry={() => undefined} />
  if (isEmpty) return <EmptyState title={emptyLabel ?? 'Nothing here yet'} description="" />
  return null
}

function RevenueDayView({ date, onViewInvoices }: { date: string; onViewInvoices: (date: string) => void }) {
  const { data, isLoading, isError } = useQuery<RevenueDayDetail>({
    queryKey: ['drill-revenue-day', date],
    queryFn: () => analyticsApi.revenueDayDrilldown(date)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null

  return (
    <div className="space-y-5">
      <div className="grid grid-cols-2 gap-3">
        <StatCard icon={DollarSign} label="Revenue this day" value={formatCurrency(data.totalAmount)} trend="Succeeded payments" tone="emerald" />
        <StatCard
          icon={CreditCard}
          label="Plan"
          value={data.subscription?.plan ?? '—'}
          trend={data.subscription?.status ?? 'No subscription'}
          tone="primary"
        />
      </div>

      <div>
        <div className="mb-3 flex items-center justify-between">
          <h3 className="text-sm font-semibold text-slate-500 dark:text-slate-400">Transactions</h3>
          {data.payments.length > 0 && (
            <button
              onClick={() => onViewInvoices(date)}
              className="flex items-center gap-1 text-sm font-medium text-primary-500 hover:underline"
            >
              View all invoices
              <ChevronRight size={14} />
            </button>
          )}
        </div>
        {data.payments.length === 0 ? (
          <EmptyState title="No transactions this day" description="No payments were recorded for this date." />
        ) : (
          <Table
            headers={['Description', 'Plan', 'Status', 'Amount', 'Time']}
            rows={data.payments.slice(0, 5).map((p) => [
              p.description ?? '—',
              p.plan ?? '—',
              p.status,
              formatCurrency(p.amount),
              new Date(p.createdAt).toLocaleTimeString()
            ])}
          />
        )}
      </div>
    </div>
  )
}

function RevenueOverviewView({
  rangeParams,
  onSelectMonth
}: {
  rangeParams: AnalyticsRangeParams
  onSelectMonth: (month: string) => void
}) {
  const { data, isLoading, isError } = useQuery<MonthlyRevenuePoint[]>({
    queryKey: ['drill-revenue-months', rangeParams],
    queryFn: () => analyticsApi.revenueByMonthDrilldown(rangeParams)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null
  if (data.length === 0) return <EmptyState title="No revenue yet" description="No monthly revenue recorded for this period." />

  const total = data.reduce((sum, p) => sum + p.value, 0)

  return (
    <div className="space-y-5">
      <StatCard icon={DollarSign} label="Total revenue in range" value={formatCurrency(total)} trend={`${data.length} month(s)`} tone="emerald" />
      <div>
        <ResponsiveContainer width="100%" height={240}>
          <BarChart
            data={data}
            onClick={(state) => {
              const label = activeChartLabel(state)
              if (label) onSelectMonth(label)
            }}
            style={{ cursor: 'pointer' }}
          >
            <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
            <XAxis dataKey="month" tick={{ fontSize: 11 }} />
            <YAxis tick={{ fontSize: 11 }} tickFormatter={(v) => `$${v}`} />
            <Tooltip formatter={(v: number) => [`$${v.toLocaleString()}`, 'Revenue']} />
            <Bar dataKey="value" name="Revenue" fill="#10B981" radius={[8, 8, 0, 0]} />
          </BarChart>
        </ResponsiveContainer>
      </div>
      <Table
        headers={['Month', 'Revenue']}
        rows={data.map((p) => [p.month, formatCurrency(p.value)])}
        onRowClick={(i) => onSelectMonth(data[i].month)}
      />
    </div>
  )
}

function RevenueMonthView({ month, onSelectDay }: { month: string; onSelectDay: (date: string) => void }) {
  const [year, monthNum] = month.split('-').map(Number)
  const from = `${month}-01`
  const daysInMonth = new Date(year, monthNum, 0).getDate()
  const to = `${month}-${String(daysInMonth).padStart(2, '0')}`

  const { data, isLoading, isError } = useQuery<AnalyticsDashboardResponse>({
    queryKey: ['drill-revenue-month-dashboard', from, to],
    queryFn: () => analyticsApi.dashboard({ range: 'CUSTOM', from, to })
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null

  const trend = data.revenueTrend
  if (trend.length === 0 || trend.every((p) => p.value === 0)) {
    return <EmptyState title="No revenue this month" description="No payments were recorded in this month." />
  }

  return (
    <div className="space-y-5">
      <ResponsiveContainer width="100%" height={240}>
        <AreaChart
          data={trend}
          onClick={(state) => {
            const label = activeChartLabel(state)
            if (label) onSelectDay(label)
          }}
          style={{ cursor: 'pointer' }}
        >
          <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
          <XAxis dataKey="date" tick={{ fontSize: 11 }} />
          <YAxis tick={{ fontSize: 11 }} tickFormatter={(v) => `$${v}`} />
          <Tooltip formatter={(v: number) => [`$${v.toLocaleString()}`, 'Revenue']} />
          <Area type="monotone" dataKey="value" name="Revenue" stroke="#10B981" fill="#10B981" fillOpacity={0.18} strokeWidth={3} />
        </AreaChart>
      </ResponsiveContainer>
      <Table
        headers={['Day', 'Revenue']}
        rows={trend.filter((p) => p.value > 0).map((p) => [p.date, formatCurrency(p.value)])}
        onRowClick={(i) => onSelectDay(trend.filter((p) => p.value > 0)[i].date)}
      />
    </div>
  )
}

const INVOICE_STATUS_OPTIONS = [
  { value: 'SUCCEEDED', label: 'Succeeded' },
  { value: 'FAILED', label: 'Failed' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'REFUNDED', label: 'Refunded' }
]

function RevenueInvoicesView({
  date,
  onSelectInvoice
}: {
  date: string
  onSelectInvoice: (invoiceId: string, description?: string) => void
}) {
  const [page, setPage] = useState(0)
  const [search, setSearch] = useState('')
  const [status, setStatus] = useState('')
  const [sortBy, setSortBy] = useState<InvoiceSortBy>('created_at')
  const [sortDir, setSortDir] = useState<InvoiceSortDir>('desc')
  const [isExporting, setIsExporting] = useState(false)
  const size = 10

  const { data, isLoading, isError, refetch } = useQuery<InvoicePage>({
    queryKey: ['drill-invoices', date, page, search, status, sortBy, sortDir],
    queryFn: () => analyticsApi.invoicesDrilldown({ date, page, size, search, status, sortBy, sortDir })
  })

  function handleSort(key: string) {
    if (key === sortBy) {
      setSortDir((d) => (d === 'asc' ? 'desc' : 'asc'))
    } else {
      setSortBy(key as InvoiceSortBy)
      setSortDir('desc')
    }
    setPage(0)
  }

  async function handleExport(format: 'csv' | 'xlsx' | 'pdf') {
    setIsExporting(true)
    try {
      await analyticsApi.export('revenue-invoices', format, { range: 'LAST_30_DAYS' }, { date })
    } finally {
      setIsExporting(false)
    }
  }

  return (
    <div className="space-y-4">
      <StatCard icon={CreditCard} label="Invoices this day" value={String(data?.total ?? 0)} trend={date} tone="primary" />
      <DrillDownTable<PaymentRecord>
        columns={[
          { key: 'description', label: 'Description', render: (r) => r.description ?? '—' },
          { key: 'status', label: 'Status', sortable: true, render: (r) => r.status },
          {
            key: 'amount_cents',
            label: 'Amount',
            sortable: true,
            align: 'right',
            render: (r) => formatCurrency(r.amount)
          },
          {
            key: 'created_at',
            label: 'Time',
            sortable: true,
            render: (r) => new Date(r.createdAt).toLocaleTimeString()
          }
        ]}
        rows={data?.invoices ?? []}
        rowKey={(r) => r.id}
        onRowClick={(r) => onSelectInvoice(r.id, r.description ?? undefined)}
        isLoading={isLoading}
        isError={isError}
        onRetry={() => refetch()}
        emptyTitle="No invoices found"
        emptyDescription="No invoices match your search and filters for this day."
        search={search}
        onSearchChange={(v) => {
          setSearch(v)
          setPage(0)
        }}
        searchPlaceholder="Search description, plan, or invoice id…"
        filterOptions={INVOICE_STATUS_OPTIONS}
        filterValue={status}
        onFilterChange={(v) => {
          setStatus(v)
          setPage(0)
        }}
        sortBy={sortBy}
        sortDir={sortDir}
        onSortChange={handleSort}
        page={page}
        pageSize={size}
        total={data?.total ?? 0}
        onPageChange={setPage}
        onExport={handleExport}
        isExporting={isExporting}
      />
    </div>
  )
}

function InvoiceDetailView({ invoiceId }: { invoiceId: string }) {
  const { data, isLoading, isError } = useQuery<InvoiceDetail>({
    queryKey: ['drill-invoice-detail', invoiceId],
    queryFn: () => analyticsApi.invoiceDetailDrilldown(invoiceId)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return <EmptyState title="Invoice not found" description="This invoice may have been removed." />

  const p = data.payment
  return (
    <div className="space-y-5">
      <div className="grid grid-cols-2 gap-3">
        <StatCard icon={DollarSign} label="Amount" value={formatCurrency(p.amount)} trend={p.currency.toUpperCase()} tone="emerald" />
        <StatCard icon={CreditCard} label="Status" value={p.status} trend={data.subscription?.plan ?? 'No plan'} tone="primary" />
      </div>
      <div className="rounded-2xl border border-slate-200 p-5 dark:border-white/10">
        <dl className="space-y-3 text-sm">
          <div className="flex justify-between">
            <dt className="text-slate-500 dark:text-slate-400">Invoice ID</dt>
            <dd className="font-mono text-xs text-slate-700 dark:text-slate-200">{p.id}</dd>
          </div>
          <div className="flex justify-between">
            <dt className="text-slate-500 dark:text-slate-400">Description</dt>
            <dd className="text-slate-700 dark:text-slate-200">{p.description ?? '—'}</dd>
          </div>
          <div className="flex justify-between">
            <dt className="text-slate-500 dark:text-slate-400">Plan</dt>
            <dd className="text-slate-700 dark:text-slate-200">{p.plan ?? '—'}</dd>
          </div>
          <div className="flex justify-between">
            <dt className="text-slate-500 dark:text-slate-400">Date</dt>
            <dd className="text-slate-700 dark:text-slate-200">{new Date(p.createdAt).toLocaleString()}</dd>
          </div>
          {data.subscription && (
            <div className="flex justify-between">
              <dt className="text-slate-500 dark:text-slate-400">Subscription status</dt>
              <dd className="text-slate-700 dark:text-slate-200">{data.subscription.status}</dd>
            </div>
          )}
        </dl>
      </div>
    </div>
  )
}

function UsersDayView({ date, onSelectUser }: { date: string; onSelectUser: (userId: string, email: string) => void }) {
  const { data, isLoading, isError } = useQuery<ActiveUserRecord[]>({
    queryKey: ['drill-users-day', date],
    queryFn: () => analyticsApi.activeUsersDrilldown(date)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null
  if (data.length === 0) return <EmptyState title="No active users" description="No one logged in on this date." />

  return (
    <Table
      headers={['User', 'Role', 'Logins', 'Last login']}
      rows={data.map((u) => [u.email, u.role, u.loginCount, new Date(u.lastLoginAt).toLocaleTimeString()])}
      onRowClick={(i) => onSelectUser(data[i].userId, data[i].email)}
    />
  )
}

function UserProfileView({ userId, rangeParams }: { userId: string; rangeParams: AnalyticsRangeParams }) {
  const { data, isLoading, isError } = useQuery<UserProfileDetail>({
    queryKey: ['drill-user-profile', userId, rangeParams],
    queryFn: () => analyticsApi.userProfileDrilldown(userId, rangeParams)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null

  return (
    <div className="space-y-5">
      <div>
        <p className="text-lg font-semibold">{data.email}</p>
        <p className="text-sm text-slate-500 dark:text-slate-400">
          {data.role} · Joined {new Date(data.joinedAt).toLocaleDateString()}
        </p>
      </div>

      <div className="grid grid-cols-2 gap-3">
        <StatCard icon={Activity} label="Logins in range" value={data.loginCountInRange.toLocaleString()} trend="Selected period" />
        <StatCard
          icon={Clock}
          label="Last login"
          value={data.lastLoginAt ? new Date(data.lastLoginAt).toLocaleDateString() : 'Never'}
          trend="Most recent"
        />
        <StatCard icon={LifeBuoy} label="Tickets created" value={data.ticketsCreated.toLocaleString()} trend="All time" />
        <StatCard icon={CheckCircle2} label="Tickets open" value={data.ticketsOpen.toLocaleString()} trend="Currently" tone={data.ticketsOpen > 0 ? 'rose' : 'emerald'} />
      </div>

      <div>
        <h3 className="mb-3 text-sm font-semibold text-slate-500 dark:text-slate-400">Recent logins</h3>
        {data.recentLogins.length === 0 ? (
          <EmptyState title="No login history" description="This user hasn't logged in yet." />
        ) : (
          <Table
            headers={['When', 'IP address', 'Result']}
            rows={data.recentLogins.map((l) => [
              new Date(l.loginAt).toLocaleString(),
              l.ipAddress ?? '—',
              l.success ? 'Success' : 'Failed'
            ])}
          />
        )}
      </div>
    </div>
  )
}

function ApiEndpointsView({
  rangeParams,
  onSelectEndpoint
}: {
  rangeParams: AnalyticsRangeParams
  onSelectEndpoint: (endpoint: string, method: string) => void
}) {
  const { data, isLoading, isError } = useQuery<ApiEndpointSummary[]>({
    queryKey: ['drill-api-endpoints', rangeParams],
    queryFn: () => analyticsApi.apiEndpointsDrilldown(rangeParams)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null
  if (data.length === 0) return <EmptyState title="No API traffic" description="No requests were recorded for this period." />

  return (
    <Table
      headers={['Endpoint', 'Method', 'Requests', 'Avg latency', 'Errors']}
      rows={data.map((e) => [
        e.endpoint,
        e.httpMethod,
        e.requestCount.toLocaleString(),
        e.avgResponseTimeMs ? `${e.avgResponseTimeMs.toFixed(0)} ms` : '—',
        `${e.errorCount} (${e.errorRatePct.toFixed(1)}%)`
      ])}
      onRowClick={(i) => onSelectEndpoint(data[i].endpoint, data[i].httpMethod)}
    />
  )
}

function ApiRequestsView({ endpoint, method, rangeParams }: { endpoint: string; method: string; rangeParams: AnalyticsRangeParams }) {
  const [page, setPage] = useState(0)
  const size = 25
  const { data, isLoading, isError } = useQuery<ApiRequestPage>({
    queryKey: ['drill-api-requests', endpoint, method, rangeParams, page],
    queryFn: () => analyticsApi.apiRequestsDrilldown(endpoint, method, rangeParams, page, size)
  })

  if (isLoading || isError) return <DrillPanelState isLoading={isLoading} isError={isError} />
  if (!data) return null
  if (data.requests.length === 0) return <EmptyState title="No requests" description="No individual log entries for this endpoint in this period." />

  const totalPages = Math.max(1, Math.ceil(data.total / size))

  return (
    <div className="space-y-4">
      <Table
        headers={['Status', 'Latency', 'User', 'Time']}
        rows={data.requests.map((r) => [
          <span key="status" className={r.statusCode >= 400 ? 'font-medium text-rose-500' : 'font-medium text-emerald-500'}>
            {r.statusCode}
          </span>,
          `${r.responseTimeMs} ms`,
          r.userEmail ?? '—',
          new Date(r.createdAt).toLocaleString()
        ])}
      />
      <div className="flex items-center justify-between text-sm text-slate-500 dark:text-slate-400">
        <span>
          Page {page + 1} of {totalPages} · {data.total.toLocaleString()} total
        </span>
        <div className="flex gap-2">
          <button
            disabled={page === 0}
            onClick={() => setPage((p) => Math.max(0, p - 1))}
            className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40 dark:border-white/10"
          >
            Prev
          </button>
          <button
            disabled={page + 1 >= totalPages}
            onClick={() => setPage((p) => p + 1)}
            className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40 dark:border-white/10"
          >
            Next
          </button>
        </div>
      </div>
    </div>
  )
}

function OverviewSection({ data }: { data: AnalyticsDashboardResponse }) {
  const o = data.overview
  return (
    <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
      <StatCard icon={Users} label="Total Users" value={o.totalUsers.toLocaleString()} trend={formatPct(o.userGrowthPct)} tone={trendTone(o.userGrowthPct)} />
      <StatCard icon={Activity} label="Active Users" value={o.activeUsers.toLocaleString()} trend="In range" />
      <StatCard icon={UserPlus} label="New Users" value={o.newUsers.toLocaleString()} trend={formatPct(o.userGrowthPct)} tone={trendTone(o.userGrowthPct)} />
      <StatCard icon={DollarSign} label="Total Revenue" value={formatCurrency(o.totalRevenue)} trend={formatPct(o.revenueGrowthPct)} tone={trendTone(o.revenueGrowthPct)} />
      <StatCard icon={CreditCard} label="MRR" value={formatCurrency(o.mrr)} trend="Run-rate" tone="primary" />
      <StatCard icon={TrendingUp} label="ARR" value={formatCurrency(o.arr)} trend="Run-rate" tone="primary" />
      <StatCard icon={Zap} label="API Requests" value={o.apiRequests.toLocaleString()} trend={formatPct(o.apiRequestGrowthPct)} tone={trendTone(o.apiRequestGrowthPct)} />
      <StatCard icon={Database} label="Storage Usage" value={formatBytes(o.storageUsedBytes)} trend="Current" />
      <StatCard icon={Server} label="Active Sessions" value={o.activeSessions.toLocaleString()} trend="Last 24h" />
      <StatCard icon={LifeBuoy} label="Tickets Created" value={o.ticketsCreated.toLocaleString()} trend={formatPct(o.ticketGrowthPct)} tone={trendTone(o.ticketGrowthPct)} />
      <StatCard icon={CheckCircle2} label="Tickets Closed" value={o.ticketsClosed.toLocaleString()} trend="In range" tone="emerald" />
      <StatCard icon={Clock} label="Avg Response Time" value={formatMinutes(o.avgResponseTimeMinutes)} trend="First response" />
    </div>
  )
}

function ChartsSection({ data, onDrill }: { data: AnalyticsDashboardResponse; onDrill: (view: DrillView) => void }) {
  const hasUserGrowth = data.userGrowth.length > 0
  const hasRevenue = data.revenueTrend.some((p) => p.value > 0)
  const hasApiUsage = data.apiUsage.some((p) => p.value > 0)
  const hasDau = data.dailyActiveUsers.some((p) => p.value > 0)
  const hasMau = data.monthlyActiveUsers.some((p) => p.activeUsers > 0)
  const hasSubs = data.subscriptionGrowth.length > 0
  const hasLogins = data.loginActivity.some((p) => p.value > 0)
  const hasResolution = data.ticketResolutionTime.some((p) => p.resolvedCount > 0)

  return (
    <div className="grid gap-4 xl:grid-cols-2">
      <Panel title="User Growth">
        {hasUserGrowth ? (
          <ResponsiveContainer width="100%" height={280}>
            <LineChart data={data.userGrowth}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} />
              <Tooltip />
              <Line type="monotone" dataKey="totalUsers" name="Total users" stroke="rgb(var(--primary))" strokeWidth={3} dot={false} />
              <Line type="monotone" dataKey="newUsers" name="New users" stroke="#10B981" strokeWidth={2} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel title="Revenue Trend" hint="View monthly breakdown" onHintClick={() => onDrill({ kind: 'revenue-overview' })}>
        {hasRevenue ? (
          <ResponsiveContainer width="100%" height={280}>
            <AreaChart
              data={data.revenueTrend}
              onClick={(state) => {
                const label = activeChartLabel(state)
                if (label) onDrill({ kind: 'revenue-day', date: label })
              }}
              style={{ cursor: 'pointer' }}
            >
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} tickFormatter={(v) => `$${v}`} />
              <Tooltip formatter={(v: number) => [`$${v.toLocaleString()}`, 'Revenue']} />
              <Area type="monotone" dataKey="value" name="Revenue" stroke="#10B981" fill="#10B981" fillOpacity={0.18} strokeWidth={3} />
            </AreaChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel
        title="API Usage"
        hint="View endpoint breakdown"
        onHintClick={() => onDrill({ kind: 'api-endpoints' })}
      >
        {hasApiUsage ? (
          <ResponsiveContainer width="100%" height={260}>
            <BarChart data={data.apiUsage}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} />
              <Tooltip />
              <Bar dataKey="value" name="Requests" fill="rgb(var(--primary))" radius={[8, 8, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel title="Daily Active Users" hint={hasDau ? 'Click a point to see who was active' : undefined}>
        {hasDau ? (
          <ResponsiveContainer width="100%" height={260}>
            <AreaChart
              data={data.dailyActiveUsers}
              onClick={(state) => {
                const label = activeChartLabel(state)
                if (label) onDrill({ kind: 'users-day', date: label })
              }}
              style={{ cursor: 'pointer' }}
            >
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} />
              <Tooltip />
              <Area type="monotone" dataKey="value" name="DAU" stroke="#F59E0B" fill="#F59E0B" fillOpacity={0.18} strokeWidth={3} />
            </AreaChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel title="Monthly Active Users">
        {hasMau ? (
          <ResponsiveContainer width="100%" height={260}>
            <BarChart data={data.monthlyActiveUsers}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="month" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} />
              <Tooltip />
              <Bar dataKey="activeUsers" name="MAU" fill="rgb(var(--primary))" radius={[8, 8, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel title="Subscription Growth">
        {hasSubs ? (
          <ResponsiveContainer width="100%" height={260}>
            <LineChart data={data.subscriptionGrowth}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} />
              <Tooltip />
              <Line type="monotone" dataKey="activeSubscriptions" name="Active subs" stroke="rgb(var(--primary))" strokeWidth={3} dot={false} />
              <Line type="monotone" dataKey="newSubscriptions" name="New subs" stroke="#10B981" strokeWidth={2} dot={false} />
            </LineChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel title="Login Activity">
        {hasLogins ? (
          <ResponsiveContainer width="100%" height={260}>
            <BarChart data={data.loginActivity}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} />
              <Tooltip />
              <Bar dataKey="value" name="Logins" fill="#10B981" radius={[8, 8, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>

      <Panel title="Ticket Resolution Time">
        {hasResolution ? (
          <ResponsiveContainer width="100%" height={260}>
            <LineChart data={data.ticketResolutionTime}>
              <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
              <XAxis dataKey="date" tick={{ fontSize: 11 }} />
              <YAxis tick={{ fontSize: 11 }} unit="h" />
              <Tooltip formatter={(v: number) => [`${v?.toFixed?.(1) ?? 0} hrs`, 'Avg resolution']} />
              <Line type="monotone" dataKey="avgResolutionHours" name="Avg hours" stroke="#EF4444" strokeWidth={3} dot={false} connectNulls />
            </LineChart>
          </ResponsiveContainer>
        ) : (
          <ChartEmpty />
        )}
      </Panel>
    </div>
  )
}

function TablesSection({ data, onDrill }: { data: AnalyticsDashboardResponse; onDrill: (view: DrillView) => void }) {
  return (
    <div className="grid gap-4 xl:grid-cols-2">
      <Panel title="Top Customers">
        {data.topCustomers.length === 0 ? (
          <EmptyState title="No customer activity yet" description="Ticket activity from your customers will populate this table once they start reaching out." />
        ) : (
          <Table
            headers={['Customer', 'Tickets', 'Open']}
            rows={data.topCustomers.map((c) => [
              <div key="name">
                <p className="font-medium">{c.customerName}</p>
                <p className="text-xs text-slate-400">{c.customerEmail}</p>
              </div>,
              c.ticketCount,
              c.openTickets
            ])}
          />
        )}
      </Panel>

      <Panel title="Top Organizations">
        {data.topOrganizations.length === 0 ? (
          <EmptyState title="No organizations yet" description="Organizations tied to incoming tickets will show up here ranked by volume." />
        ) : (
          <Table
            headers={['Organization', 'Tickets', 'Resolved']}
            rows={data.topOrganizations.map((o) => [o.organizationName, o.ticketCount, o.resolvedCount])}
          />
        )}
      </Panel>

      <Panel title="Top API Consumers">
        {data.topApiConsumers.length === 0 ? (
          <EmptyState title="No API traffic yet" description="Requests made with your API keys will be ranked here by volume." />
        ) : (
          <Table
            headers={['API Key', 'Requests', 'Avg Latency', 'Errors']}
            rows={data.topApiConsumers.map((c) => [
              c.apiKeyName,
              c.requestCount.toLocaleString(),
              c.avgResponseTimeMs ? `${c.avgResponseTimeMs.toFixed(0)} ms` : '—',
              c.errorCount
            ])}
          />
        )}
      </Panel>

      <Panel title="Most Active Users" hint="Click a user to view their profile">
        {data.mostActiveUsers.length === 0 ? (
          <EmptyState title="No login activity yet" description="Team members who sign in will be ranked here by login count." />
        ) : (
          <Table
            headers={['User', 'Role', 'Logins', 'Last login']}
            rows={data.mostActiveUsers.map((u) => [
              u.email,
              u.role,
              u.loginCount,
              new Date(u.lastLoginAt).toLocaleString()
            ])}
            onRowClick={(i) => {
              const u = data.mostActiveUsers[i]
              onDrill({ kind: 'user-profile', userId: u.userId, email: u.email })
            }}
          />
        )}
      </Panel>
    </div>
  )
}

function AdvancedAnalyticsSection({
  rangeParams,
  enabled
}: {
  rangeParams: AnalyticsRangeParams
  enabled: boolean
}) {
  const { data, isLoading, isError, refetch } = useQuery<AdvancedAnalyticsResponse>({
    queryKey: ['analytics-advanced', rangeParams],
    queryFn: async () => analyticsApi.advanced(rangeParams),
    enabled,
    staleTime: 30_000
  })

  if (isLoading) {
    return (
      <div className="grid gap-4 xl:grid-cols-2">
        <SkeletonPanel rows={4} />
        <SkeletonPanel rows={4} />
      </div>
    )
  }

  if (isError || !data) {
    return <ErrorState onRetry={() => refetch()} />
  }

  const { metrics, peakHours, benchmarks, comparison, topBrowsers, topDevices } = data
  const hasPeakHours = peakHours.some((p) => p.requestCount > 0)

  return (
    <div className="space-y-6">
      <div>
        <h2 className="mb-3 text-sm font-semibold uppercase tracking-wide text-slate-400">Advanced Analytics</h2>
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
          <StatCard icon={TrendingDown} label="Churn Rate" value={`${metrics.churnRatePct.toFixed(1)}%`} trend="This period" tone={metrics.churnRatePct > 5 ? 'rose' : 'emerald'} />
          <StatCard icon={DollarSign} label="ARPU" value={formatCurrency(metrics.arpu)} trend="Per active user" tone="primary" />
          <StatCard icon={Gauge} label="Customer Lifetime Value" value={formatCurrency(metrics.customerLifetimeValue)} trend="Estimated" tone="primary" />
          <StatCard icon={RefreshCcw} label="Net Revenue Retention" value={`${metrics.netRevenueRetentionPct.toFixed(1)}%`} trend="vs prior period" tone={metrics.netRevenueRetentionPct >= 100 ? 'emerald' : 'rose'} />
          <StatCard icon={RefreshCcw} label="Gross Revenue Retention" value={`${metrics.grossRevenueRetentionPct.toFixed(1)}%`} trend="Excl. expansion" tone={metrics.grossRevenueRetentionPct >= 90 ? 'emerald' : 'rose'} />
          <StatCard icon={Zap} label="Avg API Response Time" value={metrics.avgApiResponseTimeMs ? `${metrics.avgApiResponseTimeMs.toFixed(0)} ms` : 'No data'} trend="This period" />
          <StatCard icon={Timer} label="Avg Session Duration" value={formatMinutes(metrics.avgSessionDurationMinutes)} trend="Ended sessions" />
          <StatCard icon={Activity} label="Trial → Active Rate" value={`${metrics.trialConversionRatePct.toFixed(1)}%`} trend="Approximate*" tone="primary" />
        </div>
        <p className="mt-2 text-xs text-slate-400">
          * Trial → Active rate is a proxy based on current subscription status, not a tracked cohort conversion — the schema doesn't retain a
          status-change history yet.
        </p>
      </div>

      <div className="grid gap-4 xl:grid-cols-2">
        <Panel title="Peak Usage Hours">
          {hasPeakHours ? (
            <ResponsiveContainer width="100%" height={260}>
              <BarChart data={peakHours}>
                <CartesianGrid strokeDasharray="3 3" stroke="currentColor" opacity={0.08} />
                <XAxis dataKey="hourOfDay" tick={{ fontSize: 11 }} tickFormatter={(h) => `${h}:00`} />
                <YAxis tick={{ fontSize: 11 }} />
                <Tooltip labelFormatter={(h) => `${h}:00`} />
                <Bar dataKey="requestCount" name="Requests" fill="rgb(var(--primary))" radius={[8, 8, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          ) : (
            <ChartEmpty />
          )}
        </Panel>

        <Panel title="Benchmarks">
          <div className="space-y-3 text-sm">
            <BenchmarkRow label="Best Revenue Day" date={benchmarks.bestRevenueDay} value={formatCurrency(benchmarks.bestRevenueAmount)} />
            <BenchmarkRow label="Worst Revenue Day" date={benchmarks.worstRevenueDay} value={formatCurrency(benchmarks.worstRevenueAmount)} />
            <BenchmarkRow label="Most Active Day" date={benchmarks.mostActiveDay} value={`${benchmarks.mostActiveDayLogins.toLocaleString()} logins`} />
          </div>
        </Panel>

        <Panel title="Period Comparison">
          <div className="space-y-3 text-sm">
            <ComparisonRow label="Revenue" current={formatCurrency(comparison.current.totalRevenue)} previous={formatCurrency(comparison.previous.totalRevenue)} />
            <ComparisonRow label="New Users" current={comparison.current.newUsers.toLocaleString()} previous={comparison.previous.newUsers.toLocaleString()} />
            <ComparisonRow label="API Requests" current={comparison.current.apiRequests.toLocaleString()} previous={comparison.previous.apiRequests.toLocaleString()} />
            <ComparisonRow label="Tickets Created" current={comparison.current.ticketsCreated.toLocaleString()} previous={comparison.previous.ticketsCreated.toLocaleString()} />
          </div>
        </Panel>

        <Panel title="Top Browsers & Devices">
          {topBrowsers.length === 0 && topDevices.length === 0 ? (
            <EmptyState title="No session data yet" description="Browser and device breakdowns populate once users start logging in." />
          ) : (
            <div className="grid grid-cols-2 gap-4">
              <div>
                <p className="mb-2 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-slate-400">
                  <Globe2 size={13} /> Browsers
                </p>
                <ul className="space-y-1.5 text-sm">
                  {topBrowsers.map((b) => (
                    <li key={b.browser} className="flex justify-between">
                      <span className="text-slate-600 dark:text-slate-300">{b.browser}</span>
                      <span className="font-medium">{b.sessionCount.toLocaleString()}</span>
                    </li>
                  ))}
                </ul>
              </div>
              <div>
                <p className="mb-2 flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-slate-400">
                  <Monitor size={13} /> Devices
                </p>
                <ul className="space-y-1.5 text-sm">
                  {topDevices.map((d) => (
                    <li key={d.device} className="flex justify-between">
                      <span className="text-slate-600 dark:text-slate-300">{d.device}</span>
                      <span className="font-medium">{d.sessionCount.toLocaleString()}</span>
                    </li>
                  ))}
                </ul>
              </div>
            </div>
          )}
        </Panel>
      </div>
    </div>
  )
}

function BenchmarkRow({ label, date, value }: { label: string; date: string | null; value: string }) {
  return (
    <div className="flex items-center justify-between rounded-xl border border-slate-100 px-3 py-2 dark:border-white/5">
      <div>
        <p className="text-slate-600 dark:text-slate-300">{label}</p>
        <p className="text-xs text-slate-400">{date ?? 'No data'}</p>
      </div>
      <span className="font-medium">{value}</span>
    </div>
  )
}

function ComparisonRow({ label, current, previous }: { label: string; current: string; previous: string }) {
  return (
    <div className="flex items-center justify-between rounded-xl border border-slate-100 px-3 py-2 dark:border-white/5">
      <span className="text-slate-600 dark:text-slate-300">{label}</span>
      <span className="text-xs text-slate-400">
        {previous} <span className="mx-1">→</span> <span className="font-medium text-slate-900 dark:text-white">{current}</span>
      </span>
    </div>
  )
}

function Table({
  headers,
  rows,
  onRowClick
}: {
  headers: string[]
  rows: (string | number | React.ReactNode)[][]
  onRowClick?: (index: number) => void
}) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-left text-sm">
        <thead className="text-xs uppercase text-slate-400">
          <tr>
            {headers.map((h) => (
              <th key={h} className="py-3 pr-4">
                {h}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100 dark:divide-white/10">
          {rows.map((row, i) => (
            <tr
              key={i}
              onClick={onRowClick ? () => onRowClick(i) : undefined}
              className={onRowClick ? 'cursor-pointer hover:bg-slate-50 dark:hover:bg-white/5' : undefined}
            >
              {row.map((cell, j) => (
                <td key={j} className="py-3 pr-4">
                  {cell}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function ChartEmpty() {
  return (
    <div className="flex h-[240px] flex-col items-center justify-center gap-2 text-center text-slate-400">
      <BarChart3 size={28} />
      <p className="text-sm">No data for this period yet</p>
    </div>
  )
}

function Panel({
  title,
  children,
  hint,
  onHintClick
}: {
  title: string
  children: React.ReactNode
  hint?: string
  onHintClick?: () => void
}) {
  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm dark:border-white/10 dark:bg-zinc-900">
      <div className="mb-5 flex items-center justify-between gap-3">
        <h2 className="font-semibold">{title}</h2>
        {hint && (
          onHintClick ? (
            <button
              onClick={onHintClick}
              className="text-xs font-medium text-primary-500 hover:text-primary-600 hover:underline"
            >
              {hint}
            </button>
          ) : (
            <span className="text-xs text-slate-400">{hint}</span>
          )
        )}
      </div>
      {children}
    </section>
  )
}
