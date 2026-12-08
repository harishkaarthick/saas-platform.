import axios from 'axios'
import { useAuthStore } from '@/store/auth'

export const api = axios.create({
  // Same-origin proxy works on hosted static sites; local dev uses the Vite proxy.
  baseURL: import.meta.env.VITE_API_URL || '/api',
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json'
  }
})

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  // Tenant scope is derived server-side from the JWT claim - never send a
  // client-supplied tenant id, it would not be trusted by the backend anyway.
  return config
})

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const status = error.response?.status
    const originalRequest = error.config
    const isPublicInvitationAccept = /\/v1\/invitations\/[^/]+\/accept$/.test(originalRequest?.url ?? '')
    if (status === 401 && originalRequest && !originalRequest._retry && !originalRequest.url?.includes('/auth/') && !isPublicInvitationAccept) {
      originalRequest._retry = true
      await useAuthStore.getState().refreshToken()
      if (!useAuthStore.getState().token) return Promise.reject(error)
      originalRequest.headers.Authorization = `Bearer ${useAuthStore.getState().token}`
      return api(originalRequest)
    }
    return Promise.reject(error)
  }
)

export type PageResponse<T> = {
  content: T[]
  number: number
  size: number
  totalPages: number
  totalElements: number
}

export type AuditLog = {
  id: string
  tenantId: string
  actorId: string | null
  userId: string | null
  actorName: string | null
  actorEmail: string | null
  actorRole: string | null
  action: string
  category: string | null
  entityType: string | null
  entityId: string | null
  entityName: string | null
  endpoint: string | null
  httpMethod: string | null
  requestId: string | null
  ipAddress: string | null
  userAgent: string | null
  browser: string | null
  operatingSystem: string | null
  deviceType: string | null
  oldValue: string | null
  newValue: string | null
  metadata: string | null
  status: string
  failureReason: string | null
  executionTime: number | null
  createdAt: string
}

export type AuditTimelineBucket = {
  key: string
  date: string
  count: number
  mostCommonAction: string
}

export type AuditStatistics = {
  todaysActions: number
  failedActions: number
  mostActiveUsers: Array<{ actorId: string | null; actorName: string; actorEmail: string; count: number }>
  topActions: Array<{ name: string; count: number }>
  activityGraph: Array<{ day: string; total: number; success: number; failed: number }>
  actionsByCategory: Array<{ name: string; count: number }>
  securityAlerts: number
}

export type Organization = {
  id: string
  name: string
  plan: string
  billingEmail: string | null
  settings: string
  status: string
  createdAt: string
  updatedAt: string
}

export type OrganizationMember = {
  id: string
  email: string
  firstName: string | null
  lastName: string | null
  role: string
  createdAt: string
}

export type Profile = {
  id: string
  email: string
  firstName: string | null
  lastName: string | null
  role: string
  tenantId: string
}

export type WorkspaceSettings = {
  id: string
  tenantId: string
  notificationEmailEnabled: boolean
  notificationDigestEnabled: boolean
  defaultTicketRouting: string
  brandColor: string
  theme: string
  timezone: string
  supportSender: string
  dataRetentionDays: number
  createdAt: string
  updatedAt: string
}

export const auditLogApi = {
  list: async (params: {
    page?: number
    size?: number
    sort?: string
    search?: string
    actor?: string
    role?: string
    action?: string
    entityType?: string
    status?: string
    fromDate?: string
    toDate?: string
    tenant?: string
    httpMethod?: string
    browser?: string
    operatingSystem?: string
  }) => (await api.get<PageResponse<AuditLog>>('/v1/audit-logs', { params })).data,
  get: async (id: string) => (await api.get<AuditLog>(`/v1/audit-logs/${id}`)).data,
  timeline: async (params: Record<string, string | number | undefined>) =>
    (await api.get<AuditTimelineBucket[]>('/v1/audit-logs/timeline', { params })).data,
  statistics: async () => (await api.get<AuditStatistics>('/v1/audit-logs/statistics')).data,
  export: async (params: Record<string, string | number | undefined>) =>
    (await api.get('/v1/audit-logs/export', { params, responseType: 'blob' })).data as Blob
}

export type OrganizationInvite = {
  id: string
  email: string
  role: string
  status: string
  createdAt: string
  expiresAt: string | null
  acceptedAt: string | null
  invitationUrl: string | null
}

export type InvitationDetails = {
  workspaceName: string
  workspaceId: string
  email: string
  role: string
  expiresAt: string
  status: string
  accountExists: boolean
}

export type AcceptInvitationResponse = {
  success: boolean
  workspaceId: string
  workspaceName: string
  role: string
  token?: string
  email?: string
  membershipId?: string
  activeMemberCount?: number
}

export const organizationApi = {
  get: async () => (await api.get<Organization>('/v1/organization')).data,
  update: async (payload: Partial<Pick<Organization, 'name' | 'plan' | 'billingEmail' | 'settings'>>) =>
    (await api.patch<Organization>('/v1/organization', payload)).data,
  members: async () => (await api.get<OrganizationMember[]>('/v1/organization/members')).data,
  deactivate: async (confirmationName: string) =>
    (await api.delete<Organization>('/v1/organization', { data: { confirmationName } })).data,
  invites: async () => (await api.get<OrganizationInvite[]>('/v1/organization/invites')).data,
  invite: async (payload: { email: string; role: string }) =>
    (await api.post<OrganizationInvite>('/v1/organization/invites', payload)).data,
  revokeInvite: async (id: string) =>
    (await api.delete<void>(`/v1/organization/invites/${id}`)).data,
  resendInvite: async (id: string) =>
    (await api.post<OrganizationInvite>(`/v1/organization/invites/${id}/resend`)).data
}

export type WebhookEventType = 'ticket.created' | 'ticket.updated' | 'invoice.paid'
export type WebhookEndpoint = { id: string; name: string; url: string; eventTypes: WebhookEventType[]; enabled: boolean; createdAt: string }
export type WebhookDelivery = { id: string; endpointId: string; eventType: string; status: string; statusCode: number | null; responseTimeMs: number | null; attemptCount: number; attemptedAt: string | null; createdAt: string; lastError: string | null }
export const webhookApi = {
  list: async () => (await api.get<WebhookEndpoint[]>('/integrations/webhooks')).data,
  create: async (payload: { name: string; url: string; eventTypes: WebhookEventType[]; enabled: boolean }) =>
    (await api.post<{ id: string; secret: string }>('/integrations/webhooks', payload)).data,
  update: async (id: string, payload: { name: string; url: string; eventTypes: WebhookEventType[]; enabled: boolean }) =>
    api.put(`/integrations/webhooks/${id}`, payload),
  remove: async (id: string) => api.delete(`/integrations/webhooks/${id}`),
  test: async (id: string) => api.post(`/integrations/webhooks/${id}/test`),
  deliveries: async () => (await api.get<WebhookDelivery[]>('/integrations/webhooks/deliveries')).data
}

export const invitationApi = {
  get: async (token: string) => (await api.get<InvitationDetails>(`/v1/invitations/${token}`)).data,
  accept: async (token: string, payload?: { password?: string }) =>
    (await api.post<AcceptInvitationResponse>(`/v1/invitations/${token}/accept`, payload ?? {})).data,
  decline: async (token: string) =>
    (await api.post<InvitationDetails>(`/v1/invitations/${token}/decline`, {})).data
}

export const profileApi = {
  get: async () => (await api.get<Profile>('/v1/profile')).data,
  update: async (payload: Partial<Pick<Profile, 'firstName' | 'lastName' | 'email'>> & { currentPassword?: string; newPassword?: string }) =>
    (await api.patch<Profile>('/v1/profile', payload)).data
}

export type UserRole = 'SUPER_ADMIN' | 'SECURITY_ADMIN' | 'OWNER' | 'ADMIN' | 'AGENT' | 'USER'
export type UserStatus = 'ACTIVE' | 'INACTIVE' | 'SUSPENDED' | 'LOCKED' | 'PENDING_INVITATION' | 'DELETED'

export type AdminUser = {
  id: string
  tenantId: string
  email: string
  firstName: string | null
  lastName: string | null
  fullName: string
  username: string | null
  phone: string | null
  organization: string | null
  avatarUrl: string | null
  role: UserRole
  status: UserStatus
  emailVerified: boolean
  mfaEnabled: boolean
  timezone: string | null
  language: string | null
  theme: string | null
  notificationPreferences: string | null
  lastLoginAt: string | null
  createdAt: string
  updatedAt: string
  invitedAt: string | null
  lockedAt: string | null
  suspendedAt: string | null
  deletedAt: string | null
}

export type UserDashboard = {
  totalUsers: number
  activeUsers: number
  suspendedUsers: number
  pendingInvitations: number
  administrators: number
  agents: number
  owners: number
  securityAdmins: number
  usersAddedThisMonth: number
  recentlyActiveUsers: number
  userGrowth: Array<{ label: string; value: number }>
  activeVsInactive: Array<{ label: string; value: number }>
  usersByRole: Array<{ label: string; value: number }>
  loginActivity: Array<{ label: string; value: number }>
  monthlyRegistrations: Array<{ label: string; value: number }>
}

export type PermissionSummary = { role: UserRole; permissions: string[]; description: string }
export type UserActivity = { action: string; category: string | null; actorName: string | null; actorEmail: string | null; ipAddress: string | null; createdAt: string }
export type UserSession = { id: string; browser: string; operatingSystem: string; ipAddress: string; country: string; city: string; timestamp: string; success: boolean; device: string; currentSession: boolean }

export const adminUserApi = {
  dashboard: async () => (await api.get<UserDashboard>('/admin/users/dashboard')).data,
  list: async (params: Record<string, string | number | boolean | undefined>) =>
    (await api.get<PageResponse<AdminUser>>('/admin/users', { params })).data,
  get: async (id: string) => (await api.get<AdminUser>(`/admin/users/${id}`)).data,
  create: async (payload: Partial<AdminUser> & { password?: string }) => (await api.post<AdminUser>('/admin/users', payload)).data,
  update: async (id: string, payload: Partial<AdminUser>) => (await api.put<AdminUser>(`/admin/users/${id}`, payload)).data,
  status: async (id: string, status: UserStatus) => (await api.patch<AdminUser>(`/admin/users/${id}/status`, { status })).data,
  role: async (id: string, role: UserRole) => (await api.patch<AdminUser>(`/admin/users/${id}/role`, { role })).data,
  invite: async (id: string) => (await api.post<AdminUser>(`/admin/users/${id}/invite`)).data,
  resetPassword: async (id: string) => (await api.post(`/admin/users/${id}/reset-password`)).data,
  remove: async (id: string) => (await api.delete(`/admin/users/${id}`)).data,
  bulk: async (payload: { action: string; userIds: string[]; role?: UserRole }) => (await api.post('/admin/users/bulk', payload)).data,
  permissions: async () => (await api.get<PermissionSummary[]>('/admin/users/permissions')).data,
  activity: async (id: string) => (await api.get<UserActivity[]>(`/admin/users/${id}/activity`)).data,
  sessions: async (id: string) => (await api.get<UserSession[]>(`/admin/users/${id}/sessions`)).data,
  export: async (params: Record<string, string | number | boolean | undefined>) => {
    const response = await api.get('/admin/users/export', { params, responseType: 'blob' })
    const format = String(params.format ?? 'csv')
    const url = window.URL.createObjectURL(response.data as Blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `users.${format === 'excel' ? 'xlsx' : format}`
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
  }
}

export const workspaceSettingsApi = {
  get: async () => (await api.get<WorkspaceSettings>('/v1/workspace-settings')).data,
  update: async (payload: Partial<Omit<WorkspaceSettings, 'id' | 'tenantId' | 'createdAt' | 'updatedAt'>>) =>
    (await api.put<WorkspaceSettings>('/v1/workspace-settings', payload)).data
}

export type CheckoutSessionResponse = { id: string; url: string }
export type PortalSessionResponse = { url: string }

// Mirrors com.saas.platform.billing.BillingController.SubscriptionResponse
export type SubscriptionStatus = 'TRIAL' | 'ACTIVE' | 'PAST_DUE' | 'UNPAID' | 'CANCELED' | 'EXPIRED'
export interface SubscriptionResponse {
  plan: string
  status: SubscriptionStatus
  billingInterval: string
  currentPeriodStart: string | null
  currentPeriodEnd: string | null
  trialEnd: string | null
  cancelAtPeriodEnd: boolean
  gracePeriodEnd: string | null
  pendingPlan: string | null
  pendingPlanEffectiveAt: string | null
}

// Mirrors com.saas.platform.billing.BillingController.InvoiceResponse
export interface InvoiceResponse {
  id: string
  invoiceNumber: string | null
  plan: string | null
  amountDue: number
  amountPaid: number
  tax: number
  currency: string
  status: 'DRAFT' | 'OPEN' | 'PAID' | 'UNCOLLECTIBLE' | 'VOID' | string
  hostedInvoiceUrl: string | null
  invoicePdfUrl: string | null
  paymentMethod: string | null
  dueDate: string | null
  paidAt: string | null
  createdAt: string
}

// Mirrors org.springframework.data.domain.Page JSON serialization
export interface Page<T> {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

// Mirrors com.saas.platform.billing.BillingController.PaymentMethodResponse
export interface PaymentMethodResponse {
  id: string
  brand: string | null
  last4: string | null
  expMonth: number | null
  expYear: number | null
  cardHolder: string | null
  isDefault: boolean
  expired: boolean
}

// Mirrors UsageCalculationService's usage type constants
export type UsageMap = Record<'API_CALLS' | 'STORAGE_BYTES' | 'AI_CREDITS' | 'WORKSPACE_USERS' | 'PROJECTS' | 'UPLOADS' | string, number>


export type AnalyticsRangeKey = 'TODAY' | 'YESTERDAY' | 'LAST_7_DAYS' | 'LAST_30_DAYS' | 'LAST_90_DAYS' | 'CUSTOM'

export type AnalyticsRangeParams = {
  range: AnalyticsRangeKey
  from?: string
  to?: string
}

export type OverviewStats = {
  totalUsers: number
  activeUsers: number
  newUsers: number
  totalRevenue: number
  mrr: number
  arr: number
  apiRequests: number
  storageUsedBytes: number
  activeSessions: number
  ticketsCreated: number
  ticketsClosed: number
  avgResponseTimeMinutes: number | null
  userGrowthPct: number
  revenueGrowthPct: number
  apiRequestGrowthPct: number
  ticketGrowthPct: number
}

export type DailyPoint = { date: string; value: number }
export type DailyValuePoint = { date: string; value: number }
export type UserGrowthPoint = { date: string; newUsers: number; totalUsers: number }
export type MonthlyActiveUsersPoint = { month: string; activeUsers: number }
export type SubscriptionGrowthPoint = { date: string; newSubscriptions: number; activeSubscriptions: number }
export type TicketResolutionPoint = { date: string; avgResolutionHours: number | null; resolvedCount: number }

export type TopCustomer = { customerName: string; customerEmail: string; ticketCount: number; openTickets: number }
export type TopOrganization = { organizationName: string; ticketCount: number; resolvedCount: number }
export type TopApiConsumer = { apiKeyId: string; apiKeyName: string; requestCount: number; avgResponseTimeMs: number | null; errorCount: number }
export type MostActiveUser = { userId: string; email: string; role: string; loginCount: number; lastLoginAt: string }

export type RevenueResponse = { totalRevenue: number; mrr: number; arr: number; trend: DailyValuePoint[] }
export type UsersResponse = {
  totalUsers: number
  newUsers: number
  activeUsers: number
  userGrowth: UserGrowthPoint[]
  dailyActiveUsers: DailyPoint[]
  monthlyActiveUsers: MonthlyActiveUsersPoint[]
}
export type ApiUsageResponse = {
  totalRequests: number
  avgResponseTimeMs: number | null
  errorRatePct: number
  usageTrend: DailyPoint[]
  topConsumers: TopApiConsumer[]
}
export type LoginsResponse = {
  totalLogins: number
  activeSessions: number
  loginActivity: DailyPoint[]
  mostActiveUsers: MostActiveUser[]
}
export type TicketsResponse = {
  ticketsCreated: number
  ticketsClosed: number
  avgResponseTimeMinutes: number | null
  createdTrend: DailyPoint[]
  closedTrend: DailyPoint[]
  resolutionTrend: TicketResolutionPoint[]
}

export type AnalyticsDashboardResponse = {
  overview: OverviewStats
  userGrowth: UserGrowthPoint[]
  revenueTrend: DailyValuePoint[]
  apiUsage: DailyPoint[]
  dailyActiveUsers: DailyPoint[]
  monthlyActiveUsers: MonthlyActiveUsersPoint[]
  subscriptionGrowth: SubscriptionGrowthPoint[]
  loginActivity: DailyPoint[]
  ticketResolutionTime: TicketResolutionPoint[]
  topCustomers: TopCustomer[]
  topOrganizations: TopOrganization[]
  topApiConsumers: TopApiConsumer[]
  mostActiveUsers: MostActiveUser[]
}

export type AdvancedMetrics = {
  churnRatePct: number
  arpu: number
  customerLifetimeValue: number
  netRevenueRetentionPct: number
  grossRevenueRetentionPct: number
  avgApiResponseTimeMs: number | null
  avgSessionDurationMinutes: number | null
  trialConversionRatePct: number
}
export type PeakHourPoint = { hourOfDay: number; requestCount: number }
export type Benchmarks = {
  bestRevenueDay: string | null
  bestRevenueAmount: number
  worstRevenueDay: string | null
  worstRevenueAmount: number
  mostActiveDay: string | null
  mostActiveDayLogins: number
}
export type PeriodComparison = { current: OverviewStats; previous: OverviewStats }
export type BrowserUsage = { browser: string; sessionCount: number }
export type DeviceUsage = { device: string; sessionCount: number }
export type AdvancedAnalyticsResponse = {
  metrics: AdvancedMetrics
  peakHours: PeakHourPoint[]
  benchmarks: Benchmarks
  comparison: PeriodComparison
  topBrowsers: BrowserUsage[]
  topDevices: DeviceUsage[]
}

// ---- Drill-down: Revenue -> Day -> Transactions ---------------------------

export type PaymentRecord = {
  id: string
  amount: number
  currency: string
  status: string
  description: string | null
  plan: string | null
  createdAt: string
}
export type SubscriptionSummary = {
  plan: string
  status: string
  currentPeriodStart: string | null
  currentPeriodEnd: string | null
  canceledAt: string | null
}
export type RevenueDayDetail = {
  day: string
  totalAmount: number
  payments: PaymentRecord[]
  subscription: SubscriptionSummary | null
}

// ---- Drill-down: Users -> Day -> User -> Profile --------------------------

export type ActiveUserRecord = { userId: string; email: string; role: string; loginCount: number; lastLoginAt: string }
export type LoginRecord = { loginAt: string; ipAddress: string | null; userAgent: string | null; success: boolean }
export type UserProfileDetail = {
  userId: string
  email: string
  role: string
  joinedAt: string
  loginCountInRange: number
  lastLoginAt: string | null
  ticketsCreated: number
  ticketsOpen: number
  recentLogins: LoginRecord[]
}

// ---- Drill-down: API Usage -> Endpoints -> Requests -----------------------

export type ApiEndpointSummary = {
  endpoint: string
  httpMethod: string
  requestCount: number
  avgResponseTimeMs: number | null
  errorCount: number
  errorRatePct: number
}
export type ApiRequestRecord = {
  id: string
  endpoint: string
  httpMethod: string
  statusCode: number
  responseTimeMs: number
  userEmail: string | null
  createdAt: string
}
export type ApiRequestPage = { requests: ApiRequestRecord[]; total: number; page: number; size: number }

// ---- Drill-down: Revenue Overview -> Monthly -> Daily -> Invoices ---------

export type MonthlyRevenuePoint = { month: string; value: number }
export type InvoicePage = { invoices: PaymentRecord[]; total: number; page: number; size: number }
export type InvoiceDetail = { payment: PaymentRecord; subscription: SubscriptionSummary | null }
export type InvoiceSortBy = 'created_at' | 'amount_cents' | 'status' | 'description'
export type InvoiceSortDir = 'asc' | 'desc'
export type InvoiceQuery = {
  date: string
  page?: number
  size?: number
  sortBy?: InvoiceSortBy
  sortDir?: InvoiceSortDir
  status?: string
  search?: string
}

// ---- Real-time dashboard (SSE) --------------------------------------------

export type RealtimeTick = { timestamp: string; overview: OverviewStats }

/**
 * Opens a live SSE connection to /analytics/stream. Uses fetch + a manual
 * reader (rather than the native EventSource) because EventSource cannot set
 * an Authorization header, and this API is behind the same JWT auth as every
 * other analytics endpoint. Returns a disposer that closes the connection.
 */
export function openAnalyticsStream(
  params: AnalyticsRangeParams,
  handlers: { onTick: (tick: RealtimeTick) => void; onOpen?: () => void; onClose?: () => void }
): () => void {
  const controller = new AbortController()
  const query = new URLSearchParams(rangeQuery(params) as Record<string, string>).toString()
  const token = localStorage.getItem('token')

  ;(async () => {
    try {
      const response = await fetch(`${api.defaults.baseURL}/analytics/stream?${query}`, {
        headers: token ? { Authorization: `Bearer ${token}` } : {},
        signal: controller.signal
      })
      if (!response.ok || !response.body) {
        handlers.onClose?.()
        return
      }
      handlers.onOpen?.()

      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      let buffer = ''

      while (true) {
        const { value, done } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })

        const events = buffer.split('\n\n')
        buffer = events.pop() ?? ''

        for (const rawEvent of events) {
          const dataLine = rawEvent.split('\n').find((line) => line.startsWith('data:'))
          if (!dataLine) continue
          try {
            const tick = JSON.parse(dataLine.slice(5).trim()) as RealtimeTick
            handlers.onTick(tick)
          } catch {
            // Ignore a malformed/partial chunk; the next tick will arrive shortly.
          }
        }
      }
      handlers.onClose?.()
    } catch {
      if (!controller.signal.aborted) handlers.onClose?.()
    }
  })()

  return () => controller.abort()
}

function rangeQuery(params: AnalyticsRangeParams) {
  return { range: params.range, from: params.from, to: params.to }
}

export const analyticsApi = {
  overview: async (params: AnalyticsRangeParams) =>
    (await api.get<OverviewStats>('/analytics/overview', { params: rangeQuery(params) })).data,
  revenue: async (params: AnalyticsRangeParams) =>
    (await api.get<RevenueResponse>('/analytics/revenue', { params: rangeQuery(params) })).data,
  users: async (params: AnalyticsRangeParams) =>
    (await api.get<UsersResponse>('/analytics/users', { params: rangeQuery(params) })).data,
  apiUsage: async (params: AnalyticsRangeParams) =>
    (await api.get<ApiUsageResponse>('/analytics/api-usage', { params: rangeQuery(params) })).data,
  logins: async (params: AnalyticsRangeParams) =>
    (await api.get<LoginsResponse>('/analytics/logins', { params: rangeQuery(params) })).data,
  tickets: async (params: AnalyticsRangeParams) =>
    (await api.get<TicketsResponse>('/analytics/tickets', { params: rangeQuery(params) })).data,
  dashboard: async (params: AnalyticsRangeParams) =>
    (await api.get<AnalyticsDashboardResponse>('/analytics/dashboard', { params: rangeQuery(params) })).data,
  advanced: async (params: AnalyticsRangeParams) =>
    (await api.get<AdvancedAnalyticsResponse>('/analytics/advanced', { params: rangeQuery(params) })).data,
  insights: async (params: AnalyticsRangeParams) =>
    (await api.get<InsightsResponse>('/analytics/insights', { params: rangeQuery(params) })).data,
  forecast: async (params: AnalyticsRangeParams, metric: ForecastMetric, horizonDays = 14) =>
    (
      await api.get<ForecastResponse>('/analytics/forecast', {
        params: { ...rangeQuery(params), metric, horizonDays }
      })
    ).data,
  revenueDayDrilldown: async (date: string) =>
    (await api.get<RevenueDayDetail>('/analytics/drilldown/revenue/day', { params: { date } })).data,
  revenueByMonthDrilldown: async (params: AnalyticsRangeParams) =>
    (await api.get<MonthlyRevenuePoint[]>('/analytics/drilldown/revenue/months', { params: rangeQuery(params) })).data,
  invoicesDrilldown: async (query: InvoiceQuery) =>
    (
      await api.get<InvoicePage>('/analytics/drilldown/revenue/invoices', {
        params: {
          date: query.date,
          page: query.page ?? 0,
          size: query.size ?? 25,
          sortBy: query.sortBy ?? 'created_at',
          sortDir: query.sortDir ?? 'desc',
          status: query.status || undefined,
          search: query.search || undefined
        }
      })
    ).data,
  invoiceDetailDrilldown: async (invoiceId: string) =>
    (await api.get<InvoiceDetail>(`/analytics/drilldown/revenue/invoices/${invoiceId}`)).data,
  activeUsersDrilldown: async (date: string) =>
    (await api.get<ActiveUserRecord[]>('/analytics/drilldown/users/day', { params: { date } })).data,
  userProfileDrilldown: async (userId: string, params: AnalyticsRangeParams) =>
    (await api.get<UserProfileDetail>(`/analytics/drilldown/users/${userId}`, { params: rangeQuery(params) })).data,
  apiEndpointsDrilldown: async (params: AnalyticsRangeParams) =>
    (await api.get<ApiEndpointSummary[]>('/analytics/drilldown/api-usage/endpoints', { params: rangeQuery(params) })).data,
  apiRequestsDrilldown: async (
    endpoint: string,
    method: string,
    params: AnalyticsRangeParams,
    page = 0,
    size = 25
  ) =>
    (
      await api.get<ApiRequestPage>('/analytics/drilldown/api-usage/requests', {
        params: { ...rangeQuery(params), endpoint, method, page, size }
      })
    ).data,
  export: async (
    report: AnalyticsExportReport,
    format: AnalyticsExportFormat,
    params: AnalyticsRangeParams,
    extra?: { date?: string }
  ) => {
    const response = await api.get('/analytics/export', {
      params: { ...rangeQuery(params), report, format, date: extra?.date },
      responseType: 'blob'
    })
    const disposition = response.headers['content-disposition'] as string | undefined
    const match = disposition?.match(/filename="?([^"]+)"?/)
    const fileName = match?.[1] ?? `analytics-${report}.${format}`
    const url = window.URL.createObjectURL(response.data as Blob)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    link.remove()
    window.URL.revokeObjectURL(url)
  },
  getDashboardLayout: async () =>
    (await api.get<DashboardLayoutResponse>('/analytics/dashboard-preferences')).data,
  saveDashboardLayout: async (layout: WidgetLayoutItem[]) =>
    (await api.put<DashboardLayoutResponse>('/analytics/dashboard-preferences', { layout })).data,
  resetDashboardLayout: async () => {
    await api.delete('/analytics/dashboard-preferences')
  }
}

export type AnalyticsExportReport =
  | 'overview'
  | 'revenue'
  | 'revenue-invoices'
  | 'users'
  | 'api-usage'
  | 'logins'
  | 'tickets'
  | 'advanced'
  | 'dashboard'
export type AnalyticsExportFormat = 'csv' | 'xlsx' | 'pdf'

export interface AnalyticsInsight {
  type: 'POSITIVE' | 'NEGATIVE' | 'WARNING' | 'RECOMMENDATION'
  category: string
  title: string
  description: string
}

export interface InsightsResponse {
  insights: AnalyticsInsight[]
  generatedAt: string
}

export type ForecastMetric = 'REVENUE' | 'USERS' | 'API_USAGE' | 'SUBSCRIPTIONS' | 'STORAGE'

export interface ForecastPoint {
  date: string
  predicted: number
  lowerBound: number
  upperBound: number
}

export interface ForecastResponse {
  metric: ForecastMetric
  history: { date: string; value: number }[]
  forecast: ForecastPoint[]
  trendPerDay: number
  confidenceLevelPct: number
  insufficientData: boolean
}

export interface WidgetLayoutItem {
  id: string
  visible: boolean
  order: number
  size: 'half' | 'full'
}

export interface DashboardLayoutResponse {
  layout: WidgetLayoutItem[]
  isDefault: boolean
}

export const billingApi = {
  createCheckoutSession: async (payload: { priceId: string; successUrl: string; cancelUrl: string }) =>
    (await api.post<CheckoutSessionResponse>('/billing/checkout-session', payload)).data,
  createPortalSession: async (payload: { returnUrl: string }) =>
    (await api.post<PortalSessionResponse>('/billing/portal-session', payload)).data,

  getSubscription: async () =>
    (await api.get<SubscriptionResponse>('/billing/subscription')).data,
  cancelSubscription: async (immediate: boolean) =>
    (await api.post<SubscriptionResponse>('/billing/subscription/cancel', { immediate })).data,
  resumeSubscription: async () =>
    (await api.post<SubscriptionResponse>('/billing/subscription/resume')).data,
  changePlan: async (payload: { priceId: string; immediate: boolean }) =>
    (await api.post<SubscriptionResponse>('/billing/subscription/plan', payload)).data,

  getUsage: async () =>
    (await api.get<UsageMap>('/billing/usage')).data,

  listInvoices: async (params?: { page?: number; size?: number; status?: string; sortBy?: string; sortDir?: 'asc' | 'desc' }) =>
    (await api.get<Page<InvoiceResponse>>('/billing/invoices', { params })).data,
  getInvoice: async (id: string) =>
    (await api.get<InvoiceResponse>(`/billing/invoices/${id}`)).data,

  listPaymentMethods: async () =>
    (await api.get<PaymentMethodResponse[]>('/billing/payment-methods')).data,
  removePaymentMethod: async (id: string) =>
    api.delete(`/billing/payment-methods/${id}`),
  setDefaultPaymentMethod: async (id: string) =>
    api.post(`/billing/payment-methods/${id}/default`)
}
