import { useEffect, useRef, useState, type ReactNode } from 'react'
import {
  ArrowLeft,
  BowlFood,
  Clock,
  CheckCircle,
  Basket,
  X,
  WarningCircle,
} from '@phosphor-icons/react'
import { Link, useNavigate } from 'react-router-dom'
import type { RecipeSummary } from '../types'
import { imageUrl, names, shortage, type Line } from './model'
import { useKitchen } from './store'

export function Photo({ dish }: { dish: RecipeSummary }) {
  const [broken, set] = useState('')
  const src = imageUrl(dish)
  return (
    <span className="photo">
      {src && src !== broken ? (
        <img loading="lazy" alt="" src={src} onError={() => set(src)} />
      ) : (
        <BowlFood size={44} weight="duotone" />
      )}
    </span>
  )
}
// Nồi đất bốc khói. `done`: nắp bật ra một lần khi nấu xong.
export function PotArt({ done }: { done?: boolean }) {
  return (
    <svg className={done ? 'pot done' : 'pot'} viewBox="0 0 120 104" fill="none" aria-hidden="true">
      <g className="steam">
        <path d="M44 32q-7-7 0-14t0-14" />
        <path d="M60 32q-7-7 0-14t0-14" />
        <path d="M76 32q-7-7 0-14t0-14" />
      </g>
      <g className="lid">
        <path className="clay" d="M28 56q4-17 32-17t32 17z" />
        <circle className="knob" cx="60" cy="35" r="4.5" />
      </g>
      <path d="M25 64h-6q-5 0-5 5t5 5h7M95 64h6q5 0 5 5t-5 5h-7" />
      <path className="clay" d="M23 58h74v8q0 34-37 34T23 66z" />
    </svg>
  )
}
export function BasketArt() {
  return <img className="basket-art" src="/assets/kitchen/basket.webp" alt="" />
}
export function Meta({ dish, lines }: { dish: RecipeSummary; lines?: Line[] }) {
  const must = !!lines && names(lines, 'must').length > 0
  return (
    <span className="meta">
      <span>
        <Clock />
        {dish.cookTimeMinutes} phút
      </span>
      {lines && (
        <span className={must ? 'need' : 'good'}>
          {must ? <Basket /> : <CheckCircle weight="fill" />}
          {shortage(lines)}
        </span>
      )}
    </span>
  )
}
export function Sheet({
  title,
  close,
  children,
}: {
  title: string
  close: () => void
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const el = ref.current!
    el.showModal()
    return () => el.close()
  }, [])
  return (
    <dialog
      className="sheet"
      ref={ref}
      aria-label={title}
      onCancel={close}
      onClick={(e) => {
        if (e.target === e.currentTarget) close()
      }}
    >
      <div>
        <div className="between">
          <h2>{title}</h2>
          <button className="icon" aria-label="Đóng" onClick={close}>
            <X />
          </button>
        </div>
        {children}
      </div>
    </dialog>
  )
}
export function Notice({
  message,
  retry,
  children,
}: {
  message?: string
  retry?: () => void
  children?: ReactNode
}) {
  if (!message)
    return (
      <div className="notice loading" role="status">
        <PotArt />
        <p>Đang tải…</p>
      </div>
    )
  return (
    <div className="notice" role="status">
      {retry && <WarningCircle size={30} />}
      <h2>{message}</h2>
      {retry && (
        <button className="outline" onClick={retry}>
          Thử lại
        </button>
      )}
      {children}
    </div>
  )
}
export function Back({ to, label = 'Quay lại' }: { to?: string; label?: string }) {
  const nav = useNavigate(),
    { url } = useKitchen()
  return to ? (
    <Link className="text-link" to={url(to)}>
      <ArrowLeft />
      {label}
    </Link>
  ) : (
    <button
      className="text-link"
      onClick={() => (window.history.state?.idx ? nav(-1) : nav(url()))}
    >
      <ArrowLeft />
      {label}
    </button>
  )
}
