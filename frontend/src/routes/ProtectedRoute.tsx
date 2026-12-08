import { ReactNode, useEffect } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuthStore } from '@/store/auth'

export default function ProtectedRoute({ children, roles }: { children: ReactNode; roles?: string[] }) {
  const token = useAuthStore((state) => state.token)
  const sessionInitialized = useAuthStore((state) => state.sessionInitialized)
  const restoreSession = useAuthStore((state) => state.restoreSession)
  const selectedWorkspace = useAuthStore((state) => state.selectedWorkspace)
  const location = useLocation()

  useEffect(() => {
    if (!sessionInitialized) void restoreSession()
  }, [restoreSession, sessionInitialized])

  if (!sessionInitialized) {
    return <div className="flex min-h-screen items-center justify-center bg-ice-blue text-deep-navy" aria-label="Restoring session">Loading your workspace…</div>
  }

  if (!token) {
    return <Navigate to="/login" state={{ from: location }} replace />
  }

  if (!selectedWorkspace) {
    const redirect = `${location.pathname}${location.search}`
    return <Navigate to={`/select-workspace?redirect=${encodeURIComponent(redirect)}`} replace />
  }

  if (roles && roles.length > 0 && !roles.includes(selectedWorkspace.role)) {
    return <Navigate to="/tickets" replace />
  }

  return <>{children}</>
}
