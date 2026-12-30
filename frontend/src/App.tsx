import { lazy, Suspense, useEffect, useState } from 'react'
import { Navigate, Outlet, Route, Routes, useLocation } from 'react-router-dom'
import { Login } from './screens/Login'
import { Register } from './screens/Register'
import { VerifyOtp } from './screens/VerifyOtp'
import { Onboarding } from './screens/Onboarding'
import { useAuth } from './auth/AuthContext'
import { Landing } from './screens/Landing'
import { MaintenanceScreen } from './components/MaintenanceScreen'
import { setMaintenanceListener } from './lib/maintenanceSignal'

const Shell = lazy(() => import('./kitchen/Shell').then((m) => ({ default: m.Shell })))
const Today = lazy(() => import('./kitchen/Today').then((m) => ({ default: m.Today })))
const Pantry = lazy(() => import('./kitchen/Pantry').then((m) => ({ default: m.Pantry })))
const Market = lazy(() => import('./kitchen/Market').then((m) => ({ default: m.Market })))
const Shared = lazy(() => import('./kitchen/Market').then((m) => ({ default: m.Shared })))
const Cook = lazy(() => import('./kitchen/Cook').then((m) => ({ default: m.Cook })))
const Find = lazy(() => import('./kitchen/Recipes').then((m) => ({ default: m.Find })))
const Detail = lazy(() => import('./kitchen/Recipes').then((m) => ({ default: m.Detail })))
const Settings = lazy(() => import('./kitchen/Settings').then((m) => ({ default: m.Settings })))
const Chatbot = lazy(() =>
  import('./screens/Chatbot').then((module) => ({ default: module.Chatbot })),
)
const About = lazy(() => import('./screens/About').then((module) => ({ default: module.About })))
const AdminRecipes = lazy(() =>
  import('./screens/AdminRecipes').then((module) => ({ default: module.AdminRecipes })),
)
const AdminUsers = lazy(() =>
  import('./screens/AdminUsers').then((module) => ({ default: module.AdminUsers })),
)
const AdminAnalytics = lazy(() =>
  import('./screens/AdminAnalytics').then((module) => ({ default: module.AdminAnalytics })),
)
const AdminMaintenance = lazy(() =>
  import('./screens/AdminMaintenance').then((module) => ({ default: module.AdminMaintenance })),
)
const AppShell = lazy(() =>
  import('./components/AppShell').then((module) => ({ default: module.AppShell })),
)

/**
 * Chặn route cần đăng nhập. Token nằm trong cookie httpOnly nên không biết được ngay từ
 * localStorage — phải chờ AuthProvider gọi xong GET /users/me (checking) rồi mới quyết định,
 * tránh vừa lóe nội dung bảo vệ vừa văng về /login khi phiên đã hết hạn.
 */
function RequireAuth() {
  const { isAuthenticated, checking } = useAuth()
  if (checking) {
    return (
      <div className="grid min-h-[100dvh] place-items-center text-sm text-muted">Đang tải…</div>
    )
  }
  return isAuthenticated ? <Outlet /> : <Navigate to="/login" replace />
}

/**
 * Chặn route chỉ dành cho admin. Chỉ gate HIỂN THỊ — quyền thật nằm ở Recipe Service
 * (`hasRole("ADMIN")` trên POST/PATCH/DELETE /recipes), nên user tự sửa state trong trình
 * duyệt cũng chỉ thấy được cái vỏ màn, mọi thao tác ghi vẫn bị backend trả 403.
 * Không phải admin thì đưa về trang chủ chứ không phải /login — họ đã đăng nhập rồi.
 */
function RequireAdmin() {
  const { user, isAuthenticated, checking } = useAuth()
  if (checking) {
    return (
      <div className="grid min-h-[100dvh] place-items-center text-sm text-muted">Đang tải…</div>
    )
  }
  if (!isAuthenticated) return <Navigate to="/login" replace />
  return user?.role === 'ADMIN' ? <Outlet /> : <Navigate to="/" replace />
}

function kitchenRoutes() {
  return (
    <>
      <Route index element={<Today />} />
      <Route path="tu-lanh" element={<Pantry />} />
      <Route path="di-cho" element={<Market />} />
      <Route path="tim-kiem" element={<Find />} />
      <Route path="cong-thuc/:id" element={<Detail />} />
      <Route path="cong-thuc/:id/nau" element={<Cook />} />
      <Route path="nau/:date" element={<Cook />} />
      <Route path="tai-khoan/:page?" element={<Settings />} />
      <Route path="chatbot" element={<Chatbot />} />
    </>
  )
}

export function App() {
  const [maintenanceBlocked, setMaintenanceBlocked] = useState(false)

  useEffect(() => {
    setMaintenanceListener(() => setMaintenanceBlocked(true))
    return () => setMaintenanceListener(null)
  }, [])

  if (maintenanceBlocked) return <MaintenanceScreen />

  return (
    <Suspense
      fallback={
        <div role="status" className="grid min-h-[100dvh] place-items-center text-sm text-muted">
          Đang tải…
        </div>
      }
    >
      <Routes>
        <Route path="/xem-thu" element={<Shell demo />}>
          {kitchenRoutes()}
        </Route>
        <Route path="/chia-se" element={<Shared />} />
        <Route path="/landing" element={<Landing />} />
        <Route path="/ve-chung-toi" element={<About />} />
        <Route element={<RequireAdmin />}>
          <Route element={<AppShell />}>
            <Route path="/admin/cong-thuc" element={<AdminRecipes />} />
            <Route path="/admin/nguoi-dung" element={<AdminUsers />} />
            <Route path="/admin/bao-tri" element={<AdminMaintenance />} />
            <Route path="/admin/so-lieu" element={<AdminAnalytics />} />
          </Route>
        </Route>
        <Route element={<RequireAuth />}>
          {/* Không bọc AppShell — wizard full-screen riêng, cùng kiểu Login/Register/VerifyOtp. */}
          <Route path="/chao-mung" element={<Onboarding />} />
          <Route path="/goi-y" element={<Navigate to="/" replace />} />
        </Route>
        <Route element={<EntryPage />}>
          <Route path="/" element={<Shell />}>
            {kitchenRoutes()}
          </Route>
        </Route>
        <Route path="/login" element={<Login />} />
        <Route path="/register" element={<Register />} />
        <Route path="/xac-thuc-otp" element={<VerifyOtp />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Suspense>
  )
}

function EntryPage() {
  const { isAuthenticated, checking } = useAuth()
  const { pathname } = useLocation()
  if (pathname !== '/' && (checking || !isAuthenticated)) return <RequireAuth />
  // Public content can render while the server verifies the session.
  return !checking && isAuthenticated ? <Outlet /> : <Landing />
}
