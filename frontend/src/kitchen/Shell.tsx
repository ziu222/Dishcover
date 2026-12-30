import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import {
  Basket,
  BowlFood,
  CaretDown,
  Lockers,
  MagnifyingGlass,
  SignOut,
  Sparkle,
  UserCircle,
  Gear,
} from '@phosphor-icons/react'
import { MotionConfig } from 'framer-motion'
import { LarderMark } from '../components/LarderMark'
import { NotificationBell } from '../components/NotificationBell'
import { KitchenProvider, useKitchen } from './store'
import './kitchen.css'
import './screens.css'
import './motion.css'

const tabs = [
  ['', 'Hôm nay', BowlFood],
  ['/di-cho', 'Đi chợ', Basket],
  ['/tu-lanh', 'Tủ lạnh', Lockers],
] as const
function Frame() {
  const { demo, user, logout, url, failure, dismiss, book } = useKitchen()
  const { pathname } = useLocation(),
    nav = useNavigate()
  const [open, set] = useState(false)
  const menu = useRef<HTMLDivElement>(null)
  useEffect(() => {
    set(false)
    window.scrollTo(0, 0)
  }, [pathname])
  useEffect(() => {
    if (!demo) return
    const title = document.title
    document.title = 'Larder · Bản xem thử với dữ liệu mẫu'
    return () => {
      document.title = title
    }
  }, [demo])
  useEffect(() => {
    function dismiss(e: Event) {
      if (!menu.current?.contains(e.target as Node)) set(false)
    }
    function key(e: KeyboardEvent) {
      if (e.key === 'Escape') set(false)
    }
    document.addEventListener('pointerdown', dismiss)
    document.addEventListener('keydown', key)
    return () => {
      document.removeEventListener('pointerdown', dismiss)
      document.removeEventListener('keydown', key)
    }
  }, [])
  const left = book.list.filter((l) => !l.checked && !l.review).length
  const cook = pathname.includes('/nau/') || pathname.endsWith('/nau')
  const chat = pathname.endsWith('/chatbot')
  return (
    <div className="kitchen">
      {!cook && (
        <header className="mast">
          <div>
            <Link className="wordmark" to={url()}>
              <LarderMark size={30} />
              <span>
                Larder<b>.</b>
              </span>
            </Link>
            <nav aria-label="Menu chính">
              {tabs.map(([path, label, Icon]) => (
                <NavLink key={path} to={url(path)} end>
                  {({ isActive }) => (
                    <>
                      <span className="tab-icon">
                        <Icon weight={isActive ? 'fill' : 'regular'} />
                        {path === '/di-cho' && left > 0 && (
                          <b key={left} aria-label={'còn ' + left + ' thứ phải mua'}>
                            {left}
                          </b>
                        )}
                      </span>
                      {label}
                    </>
                  )}
                </NavLink>
              ))}
            </nav>
            <Link aria-label="Tìm món" className="finder" to={url('/tim-kiem')}>
              <MagnifyingGlass />
              <span>Tìm món</span>
            </Link>
            {!chat && (
              <Link className="helper" to={url('/chatbot')} aria-label="Trợ lý AI">
                <Sparkle weight="fill" />
                <span>Trợ lý AI</span>
              </Link>
            )}
            {!demo && (
              <div className="bell">
                <NotificationBell />
              </div>
            )}
            <div className="profile" ref={menu}>
              <button aria-label="Menu tài khoản" aria-expanded={open} onClick={() => set(!open)}>
                <span className="avatar">
                  {user.avatarUrl ? (
                    <img src={user.avatarUrl} alt="" />
                  ) : (
                    (user.fullName || user.email).trim().split(' ').at(-1)?.[0]?.toUpperCase()
                  )}
                </span>
                <CaretDown />
              </button>
              {open && (
                <div className="popover">
                  <strong>{user.fullName || user.email}</strong>
                  {demo && <small>Bản xem thử · Dữ liệu mẫu</small>}
                  <Link to={url('/tai-khoan')} onClick={() => set(false)}>
                    <UserCircle />
                    Tài khoản
                  </Link>
                  {user.role === 'ADMIN' && (
                    <Link to="/admin/cong-thuc">
                      <Gear />
                      Quản trị
                    </Link>
                  )}
                  <button
                    onClick={async () => {
                      if (!demo) await logout()
                      nav(demo ? '/landing' : '/')
                    }}
                  >
                    <SignOut />
                    {demo ? 'Thoát xem thử' : 'Đăng xuất'}
                  </button>
                </div>
              )}
            </div>
          </div>
        </header>
      )}
      <main className={cook ? 'cooking' : chat ? 'chat' : 'workspace'}>
        <Outlet />
      </main>
      {failure && (
        <div className="toast" role="alert">
          <span>{failure}</span>
          <button onClick={dismiss}>Đóng</button>
        </div>
      )}
    </div>
  )
}
export function Shell({ demo = false }: { demo?: boolean }) {
  return (
    <KitchenProvider demo={demo}>
      <MotionConfig reducedMotion="user">
        <Frame />
      </MotionConfig>
    </KitchenProvider>
  )
}
