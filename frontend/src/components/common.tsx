import { motion } from 'framer-motion'
import { AlertCircle, ArrowDown, ArrowUp, ArrowUpDown, Download, Loader2, LucideIcon, RefreshCcw, Search } from 'lucide-react'
import { ReactNode, useState } from 'react'

export type DrillDownColumn<Row> = {
  key: string
  label: string
  sortable?: boolean
  render: (row: Row) => ReactNode
  align?: 'left' | 'right'
}

export type DrillDownExportFormat = 'csv' | 'xlsx' | 'pdf'

/**
 * Reusable enterprise-style drill-down table: search, column sorting,
 * pagination, a single status/category filter, and export - all driven by
 * server-side state via callbacks so any drill-down page (invoices, requests,
 * tickets, members, ...) can share one implementation.
 */
export function DrillDownTable<Row>({
  columns,
  rows,
  rowKey,
  onRowClick,
  isLoading,
  isError,
  onRetry,
  emptyTitle = 'Nothing found',
  emptyDescription = 'Try adjusting your search or filters.',
  search,
  onSearchChange,
  searchPlaceholder = 'Search…',
  filterOptions,
  filterValue,
  onFilterChange,
  sortBy,
  sortDir,
  onSortChange,
  page,
  pageSize,
  total,
  onPageChange,
  onExport,
  isExporting
}: {
  columns: DrillDownColumn<Row>[]
  rows: Row[]
  rowKey: (row: Row) => string
  onRowClick?: (row: Row) => void
  isLoading?: boolean
  isError?: boolean
  onRetry?: () => void
  emptyTitle?: string
  emptyDescription?: string
  search?: string
  onSearchChange?: (value: string) => void
  searchPlaceholder?: string
  filterOptions?: { value: string; label: string }[]
  filterValue?: string
  onFilterChange?: (value: string) => void
  sortBy?: string
  sortDir?: 'asc' | 'desc'
  onSortChange?: (key: string) => void
  page: number
  pageSize: number
  total: number
  onPageChange: (page: number) => void
  onExport?: (format: DrillDownExportFormat) => void
  isExporting?: boolean
}) {
  const [exportOpen, setExportOpen] = useState(false)
  const totalPages = Math.max(1, Math.ceil(total / pageSize))

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-2">
        {onSearchChange && (
          <div className="relative min-w-[220px] flex-1">
            <Search size={15} className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" />
            <input
              value={search}
              onChange={(e) => onSearchChange(e.target.value)}
              placeholder={searchPlaceholder}
              className="w-full rounded-xl border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm dark:border-white/10 dark:bg-zinc-950"
            />
          </div>
        )}
        {filterOptions && onFilterChange && (
          <select
            value={filterValue}
            onChange={(e) => onFilterChange(e.target.value)}
            className="rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm dark:border-white/10 dark:bg-zinc-950"
          >
            <option value="">All statuses</option>
            {filterOptions.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        )}
        {onExport && (
          <div className="relative ml-auto">
            <button
              onClick={() => setExportOpen((v) => !v)}
              disabled={isExporting}
              className="flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-3 py-2 text-sm font-medium text-slate-600 disabled:opacity-50 dark:border-white/10 dark:bg-zinc-950 dark:text-slate-300"
            >
              {isExporting ? <Loader2 size={14} className="animate-spin" /> : <Download size={14} />}
              Export
            </button>
            {exportOpen && (
              <div className="absolute right-0 z-10 mt-2 w-36 rounded-xl border border-slate-200 bg-white p-1.5 shadow-lg dark:border-white/10 dark:bg-zinc-900">
                {(['csv', 'xlsx', 'pdf'] as DrillDownExportFormat[]).map((fmt) => (
                  <button
                    key={fmt}
                    onClick={() => {
                      setExportOpen(false)
                      onExport(fmt)
                    }}
                    className="block w-full rounded-lg px-3 py-1.5 text-left text-sm uppercase text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-white/5"
                  >
                    {fmt}
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      {isLoading && <SkeletonPanel rows={6} />}
      {!isLoading && isError && <ErrorState onRetry={onRetry} />}
      {!isLoading && !isError && rows.length === 0 && <EmptyState title={emptyTitle} description={emptyDescription} />}

      {!isLoading && !isError && rows.length > 0 && (
        <>
          <div className="overflow-x-auto rounded-2xl border border-slate-200 dark:border-white/10">
            <table className="w-full min-w-full text-left text-sm">
              <thead className="bg-slate-50 text-xs font-semibold uppercase tracking-wide text-slate-500 dark:bg-white/5 dark:text-slate-400">
                <tr>
                  {columns.map((col) => (
                    <th
                      key={col.key}
                      className={`px-4 py-3 ${col.align === 'right' ? 'text-right' : 'text-left'}`}
                    >
                      {col.sortable && onSortChange ? (
                        <button onClick={() => onSortChange(col.key)} className="flex items-center gap-1 hover:text-slate-800 dark:hover:text-white">
                          {col.label}
                          {sortBy === col.key ? (
                            sortDir === 'asc' ? <ArrowUp size={12} /> : <ArrowDown size={12} />
                          ) : (
                            <ArrowUpDown size={12} className="opacity-40" />
                          )}
                        </button>
                      ) : (
                        col.label
                      )}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 dark:divide-white/5">
                {rows.map((row) => (
                  <tr
                    key={rowKey(row)}
                    onClick={() => onRowClick?.(row)}
                    className={onRowClick ? 'cursor-pointer transition-colors hover:bg-slate-50 dark:hover:bg-white/5' : ''}
                  >
                    {columns.map((col) => (
                      <td key={col.key} className={`px-4 py-3 text-slate-700 dark:text-slate-200 ${col.align === 'right' ? 'text-right' : 'text-left'}`}>
                        {col.render(row)}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="flex items-center justify-between text-sm text-slate-500 dark:text-slate-400">
            <span>
              Page {page + 1} of {totalPages} · {total.toLocaleString()} total
            </span>
            <div className="flex gap-2">
              <button
                disabled={page === 0}
                onClick={() => onPageChange(Math.max(0, page - 1))}
                className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40 dark:border-white/10"
              >
                Prev
              </button>
              <button
                disabled={page + 1 >= totalPages}
                onClick={() => onPageChange(page + 1)}
                className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40 dark:border-white/10"
              >
                Next
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  )
}

export function PageHeader({
  eyebrow,
  title,
  description,
  actions
}: {
  eyebrow?: string
  title: string
  description?: string
  actions?: ReactNode
}) {
  return (
    <div className="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
      <div>
        {eyebrow && <p className="mb-2 text-xs font-semibold uppercase tracking-[0.22em] text-primary-500">{eyebrow}</p>}
        <h1 className="text-3xl font-semibold tracking-tight text-slate-950 dark:text-white">{title}</h1>
        {description && <p className="mt-2 max-w-2xl text-sm leading-6 text-slate-500 dark:text-slate-400">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  )
}

export function StatCard({
  icon: Icon,
  label,
  value,
  trend,
  tone = 'primary'
}: {
  icon: LucideIcon
  label: string
  value: string
  trend: string
  tone?: 'primary' | 'emerald' | 'amber' | 'rose'
}) {
  const tones = {
    primary: 'bg-primary-500/10 text-primary-500',
    emerald: 'bg-emerald-500/10 text-emerald-500',
    amber: 'bg-amber-500/10 text-amber-500',
    rose: 'bg-rose-500/10 text-rose-500'
  }

  return (
    <motion.div
      whileHover={{ y: -3 }}
      className="rounded-2xl border border-white/70 bg-white/85 p-5 shadow-sm shadow-slate-200/70 backdrop-blur dark:border-white/10 dark:bg-zinc-900/75 dark:shadow-black/20"
    >
      <div className="flex items-center justify-between">
        <div className={`flex h-10 w-10 items-center justify-center rounded-xl ${tones[tone]}`}>
          <Icon size={18} />
        </div>
        <span className="rounded-full bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-600 dark:bg-white/10 dark:text-slate-300">
          {trend}
        </span>
      </div>
      <div className="mt-5">
        <p className="text-sm text-slate-500 dark:text-slate-400">{label}</p>
        <p className="mt-1 text-2xl font-semibold text-slate-950 dark:text-white">{value}</p>
      </div>
    </motion.div>
  )
}

export function SkeletonPanel({ rows = 4 }: { rows?: number }) {
  return (
    <div className="rounded-2xl border border-slate-200 bg-white p-5 dark:border-white/10 dark:bg-zinc-900">
      <div className="mb-5 h-5 w-36 animate-pulse rounded bg-slate-200 dark:bg-white/10" />
      <div className="space-y-3">
        {Array.from({ length: rows }).map((_, index) => (
          <div key={index} className="h-10 animate-pulse rounded-xl bg-slate-100 dark:bg-white/10" />
        ))}
      </div>
    </div>
  )
}

export function EmptyState({ title, description, action }: { title: string; description: string; action?: ReactNode }) {
  return (
    <div className="rounded-2xl border border-dashed border-slate-300 bg-white/70 p-10 text-center dark:border-white/15 dark:bg-zinc-900/60">
      <div className="mx-auto mb-4 flex h-14 w-14 items-center justify-center rounded-2xl bg-primary-500/10 text-primary-500">
        <Loader2 size={24} />
      </div>
      <h3 className="font-semibold text-slate-950 dark:text-white">{title}</h3>
      <p className="mx-auto mt-2 max-w-md text-sm text-slate-500 dark:text-slate-400">{description}</p>
      {action && <div className="mt-5 flex justify-center">{action}</div>}
    </div>
  )
}

export function ErrorState({ onRetry }: { onRetry?: () => void }) {
  return (
    <div className="rounded-2xl border border-red-200 bg-red-50 p-6 text-red-900 dark:border-red-500/20 dark:bg-red-500/10 dark:text-red-100">
      <div className="flex items-start gap-3">
        <AlertCircle size={20} />
        <div>
          <h3 className="font-semibold">Something did not load</h3>
          <p className="mt-1 text-sm opacity-80">The request failed. Try again when the connection is ready.</p>
          {onRetry && (
            <button onClick={onRetry} className="mt-4 inline-flex items-center gap-2 rounded-xl bg-red-600 px-3 py-2 text-sm font-medium text-white">
              <RefreshCcw size={15} />
              Retry
            </button>
          )}
        </div>
      </div>
    </div>
  )
}
