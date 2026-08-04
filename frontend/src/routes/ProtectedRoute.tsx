import { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { useAuthStore } from '@/store/auth'

export default function ProtectedRoute({ children, roles }: { children: ReactNode; roles?: string[] }) {
  const token = useAuthStore((state) => state.token)
  const selectedWorkspace = useAuthStore((state) => state.selectedWorkspace)
  const location = useLocation()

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
