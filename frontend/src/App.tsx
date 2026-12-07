import { Navigate, Route, Routes } from 'react-router-dom'
import Layout from './components/Layout'
import AdminDashboard from './pages/AdminDashboard'
import AnalyticsPage from './pages/AnalyticsPage'
import AcceptInvitePage from './pages/AcceptInvitePage'
import AuditLogsPage from './pages/AuditLogsPage'
import ApiKeyManagement from './pages/ApiKeyManagement'
import { LoginPage, SignupPage, SimpleAuthPage, VerifyEmailPage } from './pages/AuthPages'
import { HomePage, SimpleMarketingPage } from './pages/MarketingPages'
import { ErrorPage, ProductPage } from './pages/ProductPages'
import {
  ApiDocsPage,
  BillingPage,
  OrganizationPage,
  ProfilePage,
  SettingsPage,
  WorkspacePage
} from './pages/WorkspacePages'
import TicketDetail from './pages/TicketDetail'
import TicketList from './pages/TicketList'
import UserManagementPage from './pages/UserManagementPage'
import WorkspaceSelectorPage from './pages/WorkspaceSelectorPage'
import ProtectedRoute from './routes/ProtectedRoute'

function ProtectedPage({ children, roles }: { children: React.ReactNode; roles?: string[] }) {
  return (
    <ProtectedRoute roles={roles}>
      <Layout>{children}</Layout>
    </ProtectedRoute>
  )
}

function App() {
  return (
    <Routes>
      <Route path="/" element={<HomePage />} />
      <Route path="/features" element={<SimpleMarketingPage title="Features" subtitle="Everything a modern SaaS team needs to operate support, billing, API access, automation, and observability." />} />
      <Route path="/pricing" element={<SimpleMarketingPage title="Pricing" subtitle="Simple plans for teams moving from manual admin work to a polished operational command center." />} />
      <Route path="/contact" element={<SimpleMarketingPage title="Contact" subtitle="Talk with the team about onboarding, enterprise controls, and platform integrations." kind="contact" />} />
      <Route path="/about" element={<SimpleMarketingPage title="About" subtitle="A focused product for teams that want their internal tools to feel as considered as their customer-facing product." />} />
      <Route path="/docs" element={<SimpleMarketingPage title="Documentation" subtitle="Implementation guides, API references, webhook examples, and operational playbooks." />} />
      <Route path="/help" element={<SimpleMarketingPage title="Help Center" subtitle="Answers for setup, authentication, billing, integrations, and workspace administration." />} />
      <Route path="/blog" element={<SimpleMarketingPage title="Blog" subtitle="Product updates, engineering notes, support automation patterns, and SaaS operations lessons." />} />
      <Route path="/careers" element={<SimpleMarketingPage title="Careers" subtitle="Join a product-minded team building the control plane for modern software companies." />} />
      <Route path="/privacy" element={<SimpleMarketingPage title="Privacy Policy" subtitle="How Apex SaaS protects customer data, workspace metadata, and operational records." kind="legal" />} />
      <Route path="/terms" element={<SimpleMarketingPage title="Terms of Service" subtitle="Plain-language terms for using Apex SaaS in production workspaces." kind="legal" />} />

      <Route path="/login" element={<LoginPage />} />
      <Route path="/signup" element={<SignupPage />} />
      <Route path="/select-workspace" element={<WorkspaceSelectorPage />} />
      <Route path="/forgot-password" element={<SimpleAuthPage title="Forgot password" description="Enter your email and we will send reset instructions if the account exists." />} />
      <Route path="/reset-password" element={<SimpleAuthPage title="Reset password" description="Verify your email and choose a new password for your workspace account." />} />
      <Route path="/verify-email" element={<VerifyEmailPage />} />
      <Route path="/accept-invite" element={<AcceptInvitePage />} />

      <Route path="/dashboard" element={<ProtectedPage roles={["OWNER", "ADMIN"]}><AdminDashboard /></ProtectedPage>} />
      <Route path="/analytics" element={<ProtectedPage roles={["OWNER", "ADMIN", "AGENT"]}><AnalyticsPage /></ProtectedPage>} />
      <Route path="/tickets" element={<ProtectedPage><TicketList /></ProtectedPage>} />
      <Route path="/tickets/:id" element={<ProtectedPage><TicketDetail /></ProtectedPage>} />
      <Route path="/api-keys" element={<ProtectedPage roles={["OWNER", "ADMIN"]}><ApiKeyManagement /></ProtectedPage>} />
      <Route path="/users" element={<ProtectedPage roles={["SUPER_ADMIN", "SECURITY_ADMIN", "OWNER", "ADMIN"]}><UserManagementPage /></ProtectedPage>} />
      <Route path="/billing" element={<ProtectedPage><BillingPage /></ProtectedPage>} />
      <Route path="/subscription" element={<ProtectedPage><ProductPage title="Subscription Management" description="Upgrade plans, manage limits, review renewal details, and monitor usage." type="billing" /></ProtectedPage>} />
      <Route path="/profile" element={<ProtectedPage><ProfilePage /></ProtectedPage>} />
      <Route path="/workspace" element={<ProtectedPage><WorkspacePage /></ProtectedPage>} />
      <Route path="/settings" element={<ProtectedPage><SettingsPage /></ProtectedPage>} />
      <Route path="/notifications" element={<ProtectedPage><ProductPage title="Notifications" description="Unread alerts, delivery preferences, routing rules, and notification history." type="notifications" /></ProtectedPage>} />
      <Route path="/audit-logs" element={<ProtectedPage roles={["SUPER_ADMIN", "SECURITY_ADMIN", "OWNER", "ADMIN"]}><AuditLogsPage /></ProtectedPage>} />
      <Route path="/integrations" element={<ProtectedPage roles={["OWNER", "ADMIN"]}><ProductPage title="Integrations" description="Manage signed outbound webhooks and review real workspace activity." type="integrations" /></ProtectedPage>} />
      <Route path="/team" element={<ProtectedPage><ProductPage title="Team Management" description="Invite teammates, assign roles, audit access, and manage groups." type="users" /></ProtectedPage>} />
      <Route path="/organization" element={<ProtectedPage><OrganizationPage /></ProtectedPage>} />
      <Route path="/api-docs" element={<ProtectedPage><ApiDocsPage /></ProtectedPage>} />

      <Route path="/500" element={<ErrorPage code="500" />} />
      <Route path="/admin" element={<Navigate to="/dashboard" replace />} />
      <Route path="*" element={<ErrorPage code="404" />} />
    </Routes>
  )
}

export default App
