import { create } from 'zustand'
import { api } from '@/lib/api'

export type WorkspaceMembership = {
  workspaceId: string
  workspaceName: string
  role: string
}

type AuthSession = {
  token: string
  accountId: string | null
  userEmail: string
  role: string | null
  selectedWorkspace: WorkspaceMembership | null
  memberships: WorkspaceMembership[]
}

type AuthResponse = {
  token: string
  accountId?: string
  email: string
  role?: string | null
  selectedWorkspaceId?: string | null
  selectedWorkspaceName?: string | null
  needsWorkspaceSelection?: boolean
  workspaces?: WorkspaceMembership[]
}

type AuthState = {
  token: string | null
  accountId: string | null
  userEmail: string | null
  role: string | null
  selectedWorkspace: WorkspaceMembership | null
  memberships: WorkspaceMembership[]
  needsWorkspaceSelection: boolean
  sessionInitialized: boolean
  setSessionFromAuthResponse: (response: AuthResponse) => boolean
  setWorkspaceSelection: (response: AuthResponse) => void
  setMemberships: (memberships: WorkspaceMembership[]) => void
  logout: () => void
  clearSession: () => void
  refreshToken: () => Promise<void>
  restoreSession: () => Promise<void>
}

const STORAGE_KEY = 'authSession'
let refreshInFlight: Promise<void> | null = null
let restoreInFlight: Promise<void> | null = null

function isTokenExpired(token: string | null): boolean {
  if (!token) return true
  try {
    const payload = token.split('.')[1]
    if (!payload) return true
    const json = atob(payload.replace(/-/g, '+').replace(/_/g, '/'))
    const decoded = JSON.parse(json) as { exp?: number }
    if (!decoded.exp) return false
    return decoded.exp * 1000 <= Date.now()
  } catch {
    return true
  }
}

function clearStoredSession() {
  localStorage.removeItem(STORAGE_KEY)
  localStorage.removeItem('token')
  localStorage.removeItem('userEmail')
}

function readSession(): AuthSession | null {
  const raw = localStorage.getItem(STORAGE_KEY)
  if (!raw) return null
  try {
    const session = JSON.parse(raw) as AuthSession
    if (isTokenExpired(session.token)) {
      clearStoredSession()
      return null
    }
    return session
  } catch {
    localStorage.removeItem(STORAGE_KEY)
    return null
  }
}

function persist(session: AuthSession) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(session))
  localStorage.setItem('token', session.token)
  localStorage.setItem('userEmail', session.userEmail)
}

function workspaceFromResponse(response: AuthResponse): WorkspaceMembership | null {
  if (!response.selectedWorkspaceId || !response.selectedWorkspaceName || !response.role) return null
  return {
    workspaceId: response.selectedWorkspaceId,
    workspaceName: response.selectedWorkspaceName,
    role: response.role
  }
}

const initial = readSession()
const fallbackToken = initial ? null : localStorage.getItem('token')
if (fallbackToken && isTokenExpired(fallbackToken)) {
  clearStoredSession()
}
const validFallbackToken = fallbackToken && !isTokenExpired(fallbackToken) ? fallbackToken : null

export const useAuthStore = create<AuthState>((set, get) => ({
  token: initial?.token ?? validFallbackToken,
  accountId: initial?.accountId ?? null,
  userEmail: initial?.userEmail ?? (validFallbackToken ? localStorage.getItem('userEmail') : null),
  role: initial?.role ?? null,
  selectedWorkspace: initial?.selectedWorkspace ?? null,
  memberships: initial?.memberships ?? [],
  needsWorkspaceSelection: false,
  sessionInitialized: Boolean(initial || validFallbackToken),
  setSessionFromAuthResponse: (response) => {
    const memberships = response.workspaces ?? []
    if (response.needsWorkspaceSelection) {
      const session: AuthSession = {
        token: response.token,
        accountId: response.accountId ?? null,
        userEmail: response.email,
        role: null,
        selectedWorkspace: null,
        memberships
      }
      persist(session)
      set({ ...session, needsWorkspaceSelection: true, sessionInitialized: true })
      return true
    }

    const selectedWorkspace = workspaceFromResponse(response)
    const session: AuthSession = {
      token: response.token,
      accountId: response.accountId ?? null,
      userEmail: response.email,
      role: response.role ?? null,
      selectedWorkspace,
      memberships: selectedWorkspace ? [selectedWorkspace] : memberships
    }
    persist(session)
    set({ ...session, needsWorkspaceSelection: false, sessionInitialized: true })
    return false
  },
  setWorkspaceSelection: (response) => {
    const selectedWorkspace = workspaceFromResponse(response)
    const session: AuthSession = {
      token: response.token,
      accountId: response.accountId ?? get().accountId,
      userEmail: response.email ?? get().userEmail ?? '',
      role: response.role ?? null,
      selectedWorkspace,
      memberships: get().memberships
    }
    persist(session)
    set({ ...session, needsWorkspaceSelection: false, sessionInitialized: true })
  },
  setMemberships: (memberships) => {
    const current = readSession()
    if (current) {
      persist({ ...current, memberships })
    }
    set({ memberships })
  },
  logout: () => {
    void api.post('/auth/logout', {}).catch(() => undefined)
    clearStoredSession()
    set({ token: null, accountId: null, userEmail: null, role: null, selectedWorkspace: null, memberships: [], needsWorkspaceSelection: false })
  },
  clearSession: () => {
    clearStoredSession()
    set({ token: null, accountId: null, userEmail: null, role: null, selectedWorkspace: null, memberships: [], needsWorkspaceSelection: false, sessionInitialized: true })
  },
  refreshToken: async () => {
    if (refreshInFlight) return refreshInFlight
    refreshInFlight = (async () => {
      try {
        const response = await api.post<AuthResponse>('/auth/refresh', {})
        get().setSessionFromAuthResponse(response.data)
      } catch {
        get().clearSession()
      }
    })().finally(() => {
      refreshInFlight = null
    })
    return refreshInFlight
  },
  restoreSession: async () => {
    if (get().sessionInitialized) return
    if (restoreInFlight) return restoreInFlight
    restoreInFlight = (async () => {
      try {
        const response = await api.post<AuthResponse>('/auth/refresh', {})
        get().setSessionFromAuthResponse(response.data)
      } catch {
        get().clearSession()
      } finally {
        set({ sessionInitialized: true })
      }
    })().finally(() => {
      restoreInFlight = null
    })
    return restoreInFlight
  }
}))
